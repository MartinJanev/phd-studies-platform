package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Slice 2.1: administrative review transitions through the real PostgreSQL guard. */
@SpringBootTest
@Testcontainers
class AdministrativeReviewServiceTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired AdministrativeReviewService service;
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
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (1,'2026/2027','Конкурс','Call','PUBLISHED', DATE '2026-03-01', DATE '2026-10-01',
                    TIMESTAMPTZ '2030-04-30 23:59+02', TIMESTAMPTZ '2030-05-15 12:00+02',
                    TIMESTAMPTZ '2030-05-25 23:59+02', TIMESTAMPTZ '2030-06-10 12:00+02',
                    TIMESTAMPTZ '2030-09-15 23:59+02', 'ФИНКИ, УКИМ',
                    'Просек и релевантност на истражувачкиот интерес.');

            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2');

            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ана','Стојанова','ana@example.mk', DATE '1998-04-12','MK','NATIONAL_ID','1204998455012');

            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
            VALUES (1,1,1,'INF-0001','SUBMITTED', TIMESTAMPTZ '2026-04-20 10:00+02');
            """);
        applicationId = 1L;
    }

    @Test
    void submitted_applications_are_listed_newest_first_for_the_queue() {
        jdbc.execute("""
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (2,'Бојан','Петров','bojan@example.mk', DATE '1997-01-10','MK','NATIONAL_ID','1001997455013'),
                   (3,'Вера','Илиева','vera@example.mk', DATE '1996-02-11','MK','NATIONAL_ID','1102996455014');

            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
            VALUES (2,2,1,'INF-0002','SUBMITTED', TIMESTAMPTZ '2026-04-21 10:00+02'),
                   (3,3,1,'INF-0003','UNDER_ADMINISTRATIVE_REVIEW', TIMESTAMPTZ '2026-04-22 10:00+02');
            """);

        assertThat(service.submittedApplications(ActorRole.ADMIN_OFFICE, "sluzba"))
                .extracting(mk.ukim.finki.phd.model.common.Application::getId)
                .containsExactly(2L, 1L);
    }

    @Test
    void complete_paperwork_moves_to_academic_review_and_audits_both_steps() {
        service.passToAcademicReview(applicationId, ActorRole.ADMIN_OFFICE, "sluzba");

        assertThat(status()).isEqualTo("UNDER_ACADEMIC_REVIEW");
        assertThat(auditRows()).extracting(row -> row.get("to_status"))
                .containsExactly("UNDER_ADMINISTRATIVE_REVIEW", "UNDER_ACADEMIC_REVIEW");
        assertThat(auditRows()).allSatisfy(row -> {
            assertThat(row).containsEntry("actor_role", "ADMIN_OFFICE");
            assertThat(row).containsEntry("actor_user", "sluzba");
        });
    }

    @Test
    void incomplete_paperwork_moves_to_ineligible_with_structured_reason() {
        service.rejectIncompleteDocuments(applicationId, ActorRole.ADMIN_OFFICE, "sluzba", "недостасува CV");

        assertThat(status()).isEqualTo("INELIGIBLE");
        assertThat(auditRows()).extracting(row -> row.get("to_status"))
                .containsExactly("UNDER_ADMINISTRATIVE_REVIEW", "INELIGIBLE");

        Map<String, Object> rejection = auditRows().get(1);
        assertThat(rejection).containsEntry("reason_code", "INCOMPLETE_DOCUMENTS");
        assertThat(rejection).containsEntry("note", "недостасува CV");
    }

    @Test
    void wrong_role_is_refused_by_the_transition_guard() {
        assertThatThrownBy(() ->
                service.passToAcademicReview(applicationId, ActorRole.CANDIDATE, "ana"))
                .isInstanceOf(TransitionNotAllowedException.class);

        assertThat(status()).isEqualTo("SUBMITTED");
        assertThat(auditRows()).isEmpty();
    }

    @Test
    void illegal_source_status_is_refused_by_the_transition_guard() {
        jdbc.execute("""
            TRUNCATE application_status_change, application RESTART IDENTITY CASCADE;
            INSERT INTO application (id, candidate_id, call_study_program_id, status)
            VALUES (1,1,1,'DRAFT');
            """);

        assertThatThrownBy(() ->
                service.passToAcademicReview(applicationId, ActorRole.ADMIN_OFFICE, "sluzba"))
                .isInstanceOf(TransitionNotAllowedException.class);

        assertThat(status()).isEqualTo("DRAFT");
        assertThat(auditRows()).isEmpty();
    }

    @Test
    void incomplete_rejection_requires_a_note() {
        assertThatThrownBy(() ->
                service.rejectIncompleteDocuments(applicationId, ActorRole.ADMIN_OFFICE, "sluzba", " "))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(status()).isEqualTo("SUBMITTED");
        assertThat(auditRows()).isEmpty();
    }

    private String status() {
        return jdbc.queryForObject("SELECT status FROM application WHERE id = ?", String.class, applicationId);
    }

    private List<Map<String, Object>> auditRows() {
        return jdbc.queryForList("""
            SELECT to_status, actor_role, actor_user, reason_code, note
              FROM application_status_change
             WHERE application_id = ?
             ORDER BY id
            """, applicationId);
    }
}
