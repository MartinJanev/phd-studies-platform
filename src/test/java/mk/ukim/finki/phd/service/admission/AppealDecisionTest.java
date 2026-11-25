package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.model.exceptions.AppealAlreadyDecidedException;
import mk.ukim.finki.phd.repository.admission.AppealRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * T4.3 — советот rules on a приговор (Art. 28(2)), once and irreversibly (Art. 28(3)).
 *
 * <p>Rows are inserted straight into their late states: V2's guard governs UPDATEs of
 * status and deliberately not INSERTs, which is the only practical way to reach
 * APPEAL_SUBMITTED without walking three slices first.
 */
@SpringBootTest
@Testcontainers
class AppealDecisionTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    private static final long MENTOR = 1L;

    @Autowired AppealService appeals;
    @Autowired AppealRepository appealRepository;
    @Autowired ApplicationRepository applications;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE appeal_document, appeal, mentor_consent, call_study_program_mentor,
                     application_status_change, application, call_study_program, candidate,
                     call, mentor, professor, study_program RESTART IDENTITY CASCADE
            """);
        // Deadlines sit in 2030 so the конкурс's рок за приговор (V16) is still open.
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Информатика','Informatics',3,180);

            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, selection_criteria)
            VALUES (1,'2030/2031','Конкурс','Call','PUBLISHED', DATE '2030-03-01', DATE '2030-10-01',
                    TIMESTAMPTZ '2030-04-30 23:59+02', TIMESTAMPTZ '2030-05-15 12:00+02',
                    TIMESTAMPTZ '2030-05-25 23:59+02', TIMESTAMPTZ '2030-06-10 12:00+02',
                    TIMESTAMPTZ '2030-09-15 23:59+02', 'Просек и истражувачки интерес.');

            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2');

            -- The person and the accreditation are separate rows since V22.
            INSERT INTO professor (id, first_name, last_name, email, title)
            VALUES (1,'Билјана','Тојтовска','biljana@finki.ukim.mk','проф. д-р');
            INSERT INTO mentor (id, professor_id, active) VALUES (1,1,TRUE);

            INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots)
            VALUES (1, 1, 5);

            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number) VALUES
              (1,'Ана','Стојанова','ana@example.mk', DATE '1998-04-12','MK','NATIONAL_ID','1204998455012'),
              (2,'Марко','Петров','marko@example.mk', DATE '1997-02-03','MK','NATIONAL_ID','0302997455011');
            """);
    }

    /** An application at APPEAL_SUBMITTED with a приговор filed against it; returns the appeal id. */
    private Long appealed(long applicationId, long candidateId, boolean withMentorConsent) {
        jdbc.update("""
                INSERT INTO application (id, candidate_id, call_study_program_id, application_code,
                                         status, submitted_at, proposed_mentor_id)
                VALUES (?, ?, 1, ?, 'APPEAL_SUBMITTED', TIMESTAMPTZ '2030-04-20 10:00+02', ?)
                """, applicationId, candidateId, "INF-2030-" + applicationId, MENTOR);
        if (withMentorConsent) {
            // Art. 31: V3 refuses PRELIMINARY_ACCEPTED without the mentor's initial consent.
            jdbc.update("""
                    INSERT INTO mentor_consent (application_id, mentor_id, stage, granted)
                    VALUES (?, ?, 'INITIAL', TRUE)
                    """, applicationId, MENTOR);
        }
        jdbc.update("""
                INSERT INTO appeal (application_id, appeal_type_code, preliminary_status,
                                    rationale, submitted_at)
                VALUES (?, 'ELIGIBILITY', 'PRELIMINARY_REJECTED', 'Просекот е пресметан погрешно.', now())
                """, applicationId);
        return jdbc.queryForObject(
                "SELECT id FROM appeal WHERE application_id = ?", Long.class, applicationId);
    }

    @Test
    void upholding_an_appeal_routes_back_to_preliminary_accepted() {
        Long appealId = appealed(1L, 1L, true);

        appeals.decide(appealId, "ACCEPTED", "  Приговорот е основан.  ", ActorRole.SP_COUNCIL, "sovet");

        var appeal = appealRepository.findById(appealId).orElseThrow();
        assertThat(appeal.getDecision()).isEqualTo("ACCEPTED");
        assertThat(appeal.getDecisionRationale()).isEqualTo("Приговорот е основан.");
        assertThat(appeal.getDecidedBy()).isEqualTo("sovet");
        assertThat(appeal.getDecidedAt()).isNotNull();

        // D2: back to PRELIMINARY_*, so the Стручен совет still authors every FINAL_*.
        assertThat(applications.findById(1L).orElseThrow().getStatus()).isEqualTo("PRELIMINARY_ACCEPTED");
        assertThat(jdbc.queryForObject("""
                SELECT actor_role FROM application_status_change
                 WHERE application_id = 1 AND to_status = 'PRELIMINARY_ACCEPTED'
                """, String.class)).isEqualTo("SP_COUNCIL");
    }

    @Test
    void dismissing_an_appeal_records_the_structured_reason() {
        Long appealId = appealed(1L, 1L, true);

        appeals.decide(appealId, "REJECTED", "Приговорот е неоснован.", ActorRole.SP_COUNCIL, "sovet");

        assertThat(applications.findById(1L).orElseThrow().getStatus()).isEqualTo("PRELIMINARY_REJECTED");
        // T14 carries requires_reason, and invariant 5 forbids free text alone.
        assertThat(jdbc.queryForObject("""
                SELECT reason_code FROM application_status_change
                 WHERE application_id = 1 AND to_status = 'PRELIMINARY_REJECTED'
                """, String.class)).isEqualTo("APPEAL_DISMISSED");
    }

    @Test
    void a_second_ruling_is_refused() {
        Long appealId = appealed(1L, 1L, true);
        appeals.decide(appealId, "REJECTED", "Неоснован.", ActorRole.SP_COUNCIL, "sovet");

        assertThatThrownBy(() -> appeals.decide(appealId, "ACCEPTED", "Предомислување.",
                ActorRole.SP_COUNCIL, "sovet"))
                .isInstanceOf(AppealAlreadyDecidedException.class);
    }

    @Test
    void the_database_refuses_to_change_a_recorded_decision() {
        // Art. 28(3) as a trigger — the authority behind the check above.
        Long appealId = appealed(1L, 1L, true);
        appeals.decide(appealId, "REJECTED", "Неоснован.", ActorRole.SP_COUNCIL, "sovet");

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE appeal SET decision = 'ACCEPTED' WHERE id = ?", appealId))
                .isInstanceOf(Exception.class);
    }

    @Test
    void a_ruling_without_reasons_is_refused() {
        Long appealId = appealed(1L, 1L, true);

        assertThatThrownBy(() -> appeals.decide(appealId, "REJECTED", "   ", ActorRole.SP_COUNCIL, "sovet"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void an_unsupported_decision_value_is_refused() {
        // The V8 CHECK still permits PARTIALLY_ACCEPTED; the application does not produce it.
        Long appealId = appealed(1L, 1L, true);

        assertThatThrownBy(() -> appeals.decide(appealId, "PARTIALLY_ACCEPTED", "Делумно.",
                ActorRole.SP_COUNCIL, "sovet"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(appealRepository.findById(appealId).orElseThrow().getDecision()).isNull();
    }

    @Test
    void a_role_without_the_edge_cannot_rule() {
        Long appealId = appealed(1L, 1L, true);

        assertThatThrownBy(() -> appeals.decide(appealId, "REJECTED", "Не сум совет.",
                ActorRole.ADMIN_OFFICE, "sluzba"))
                .isInstanceOf(TransitionNotAllowedException.class);
        // The whole ruling rolls back — no decided приговор on an unchanged application.
        assertThat(appealRepository.findById(appealId).orElseThrow().getDecision()).isNull();
        assertThat(applications.findById(1L).orElseThrow().getStatus()).isEqualTo("APPEAL_SUBMITTED");
    }

    @Test
    void upholding_is_refused_without_the_mentors_consent() {
        // V3 gate, Art. 31. The приговор stays open rather than half-decided.
        Long appealId = appealed(1L, 1L, false);

        assertThatThrownBy(() -> appeals.decide(appealId, "ACCEPTED", "Основан.",
                ActorRole.SP_COUNCIL, "sovet"))
                .isInstanceOf(TransitionNotAllowedException.class);
        assertThat(appealRepository.findById(appealId).orElseThrow().getDecision()).isNull();
    }

    @Test
    void upholding_is_refused_when_the_programme_has_no_free_place() {
        // One place, already taken by an admitted candidate (Art. 20(5)).
        jdbc.update("UPDATE call_study_program SET available_slots = 1 WHERE id = 1");
        jdbc.update("""
                INSERT INTO application (id, candidate_id, call_study_program_id, application_code,
                                         status, submitted_at, proposed_mentor_id)
                VALUES (9, 2, 1, 'INF-2030-9', 'FINAL_ACCEPTED', TIMESTAMPTZ '2030-04-20 10:00+02', ?)
                """, MENTOR);
        Long appealId = appealed(1L, 1L, true);

        assertThatThrownBy(() -> appeals.decide(appealId, "ACCEPTED", "Основан.",
                ActorRole.SP_COUNCIL, "sovet"))
                .isInstanceOf(TransitionNotAllowedException.class);
        assertThat(appealRepository.findById(appealId).orElseThrow().getDecision()).isNull();
    }

    @Test
    void the_inbox_shows_only_appeals_nobody_has_ruled_on() {
        Long undecided = appealed(1L, 1L, true);
        Long decided = appealed(2L, 2L, true);
        appeals.decide(decided, "REJECTED", "Неоснован.", ActorRole.SP_COUNCIL, "sovet");

        assertThat(appeals.awaitingDecision())
                .extracting(a -> a.getId())
                .containsExactly(undecided);
    }
}
