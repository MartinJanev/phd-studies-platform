package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.enumerations.RejectionReason;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration test for the guarded transition service against real PostgreSQL.
 *
 * <p>Deliberately NOT {@code @Transactional}: a trigger rejection aborts the Postgres
 * transaction, so a shared test transaction would poison every assertion after the first
 * expected failure. Each service call gets its own transaction; state is reset per test.
 */
@SpringBootTest
@Testcontainers
class ApplicationTransitionServiceTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired ApplicationTransitionService service;
    @Autowired JdbcTemplate jdbc;

    private Long applicationId;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE application_status_change, application, call_study_program,
                     candidate, call, study_program RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Информатика','Informatics',3,180);

            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, selection_criteria)
            VALUES (1,'2026/2027','Конкурс','Call','PUBLISHED', DATE '2026-03-01', DATE '2026-10-01',
                    TIMESTAMPTZ '2026-04-30 23:59+02', TIMESTAMPTZ '2026-05-15 12:00+02',
                    TIMESTAMPTZ '2026-05-25 23:59+02', TIMESTAMPTZ '2026-06-10 12:00+02',
                    TIMESTAMPTZ '2026-09-15 23:59+02', 'Просек и релевантност на истражувачкиот интерес.');

            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2');

            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ана','Стојанова','ana@example.mk', DATE '1998-04-12','MK','NATIONAL_ID','1204998455012');

            -- seeded already SUBMITTED (the V2 guard governs UPDATEs, not inserts)
            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
            VALUES (1,1,1,'INF-0001','SUBMITTED', TIMESTAMPTZ '2026-04-20 10:00+02');
            """);
        applicationId = 1L;
    }

    private String status() {
        return jdbc.queryForObject("SELECT status FROM application WHERE id = ?", String.class, applicationId);
    }

    @Test
    void performs_a_legal_transition_and_writes_the_audit_row() {
        service.transition(applicationId, ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW,
                ActorRole.ADMIN_OFFICE, "sluzba.filip");

        assertThat(status()).isEqualTo("UNDER_ADMINISTRATIVE_REVIEW");

        var audit = jdbc.queryForMap("""
            SELECT from_status, to_status, actor_role, actor_user
              FROM application_status_change WHERE application_id = ?
            """, applicationId);
        assertThat(audit).containsEntry("from_status", "SUBMITTED")
                .containsEntry("to_status", "UNDER_ADMINISTRATIVE_REVIEW")
                .containsEntry("actor_role", "ADMIN_OFFICE")
                .containsEntry("actor_user", "sluzba.filip");
    }

    @Test
    void rejects_a_transition_the_role_may_not_make() {
        // SUBMITTED -> UNDER_ADMINISTRATIVE_REVIEW is the admin office's move, not the candidate's
        assertThatThrownBy(() -> service.transition(applicationId,
                ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW, ActorRole.CANDIDATE, "ana"))
                .isInstanceOf(TransitionNotAllowedException.class);

        assertThat(status()).isEqualTo("SUBMITTED");
        assertThat(auditCount()).isZero();
    }

    @Test
    void rejects_an_illegal_jump() {
        assertThatThrownBy(() -> service.transition(applicationId,
                ApplicationStatus.ENROLLED, ActorRole.ADMIN_OFFICE, "sluzba.filip"))
                .isInstanceOf(TransitionNotAllowedException.class);

        assertThat(status()).isEqualTo("SUBMITTED");
    }

    @Test
    void requires_a_structured_reason_where_the_database_demands_one() {
        service.transition(applicationId, ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW,
                ActorRole.ADMIN_OFFICE, "sluzba.filip");

        // → INELIGIBLE carries requires_reason = true
        assertThatThrownBy(() -> service.transition(applicationId,
                ApplicationStatus.INELIGIBLE, ActorRole.ADMIN_OFFICE, "sluzba.filip"))
                .isInstanceOf(TransitionNotAllowedException.class);

        assertThat(status()).isEqualTo("UNDER_ADMINISTRATIVE_REVIEW");
    }

    @Test
    void records_the_structured_reason_when_supplied() {
        service.transition(applicationId, ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW,
                ActorRole.ADMIN_OFFICE, "sluzba.filip");
        service.transition(applicationId, ApplicationStatus.INELIGIBLE,
                ActorRole.ADMIN_OFFICE, "sluzba.filip",
                RejectionReason.INCOMPLETE_DOCUMENTS, "недостасува CV");

        assertThat(status()).isEqualTo("INELIGIBLE");

        var reason = jdbc.queryForObject("""
            SELECT reason_code FROM application_status_change
             WHERE application_id = ? AND to_status = 'INELIGIBLE'
            """, String.class, applicationId);
        assertThat(reason).isEqualTo("INCOMPLETE_DOCUMENTS");
    }

    @Test
    void refuses_to_act_without_an_actor() {
        assertThatThrownBy(() -> service.transition(applicationId,
                ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW, ActorRole.ADMIN_OFFICE, "  "))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(status()).isEqualTo("SUBMITTED");
    }

    /** Review happens after the submission window: a CLOSED конкурс must not freeze its applications. */
    @Test
    void a_status_change_still_works_after_the_call_is_closed() {
        closeTheCall();

        service.transition(applicationId, ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW,
                ActorRole.ADMIN_OFFICE, "sluzba.filip");

        assertThat(status()).isEqualTo("UNDER_ADMINISTRATIVE_REVIEW");
    }

    @Test
    void moving_the_submission_instant_after_the_call_is_closed_is_still_refused() {
        closeTheCall();

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE application SET submitted_at = submitted_at + INTERVAL '1 minute' WHERE id = ?",
                applicationId))
                .hasMessageContaining("cannot submit to a конкурс in status CLOSED");
    }

    private void closeTheCall() {
        jdbc.update("UPDATE call SET status = 'ACTIVE' WHERE id = 1");
        jdbc.update("UPDATE call SET status = 'CLOSED' WHERE id = 1");
    }

    @Test
    void the_actor_setting_does_not_leak_to_a_later_transaction() {
        service.transition(applicationId, ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW,
                ActorRole.ADMIN_OFFICE, "sluzba.filip");

        // A fresh statement outside any service transaction must see no actor left behind —
        // set_config(..., true) is transaction-scoped, so the pooled connection is clean.
        String leaked = jdbc.queryForObject("SELECT current_setting('app.actor_user', true)", String.class);
        assertThat(leaked).isNullOrEmpty();
    }

    private Integer auditCount() {
        return jdbc.queryForObject(
                "SELECT count(*) FROM application_status_change WHERE application_id = ?",
                Integer.class, applicationId);
    }
}
