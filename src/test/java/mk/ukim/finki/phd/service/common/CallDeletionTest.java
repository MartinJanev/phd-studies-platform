package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.exceptions.CallNotDeletableException;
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

/** Deleting a конкурс: only while it is a draft, and only while nobody has applied. */
@SpringBootTest
@Testcontainers
class CallDeletionTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired CallService calls;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE application, call_study_program, candidate, call, study_program
            RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Информатика','Informatics',3,180);

            -- 1 draft, 2 published, both otherwise identical
            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (1,'2030/2031','Нацрт','Draft','DRAFT', NULL, DATE '2030-10-01',
                    TIMESTAMPTZ '2030-04-30 21:59Z', TIMESTAMPTZ '2030-05-15 10:00Z',
                    TIMESTAMPTZ '2030-05-25 21:59Z', TIMESTAMPTZ '2030-06-10 10:00Z',
                    TIMESTAMPTZ '2030-09-15 21:59Z','ФИНКИ','Критериуми'),
                   (2,'2031/2032','Објавен','Published','PUBLISHED', DATE '2031-03-01', DATE '2031-10-01',
                    TIMESTAMPTZ '2031-04-30 21:59Z', TIMESTAMPTZ '2031-05-15 10:00Z',
                    TIMESTAMPTZ '2031-05-25 21:59Z', TIMESTAMPTZ '2031-06-10 10:00Z',
                    TIMESTAMPTZ '2031-09-15 21:59Z','ФИНКИ','Критериуми');

            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2'),
                   (2,2,1,10,60000,300,360,8.00,'B2');
            """);
    }

    @Test
    void a_draft_is_deleted_and_takes_its_programmes_with_it() {
        calls.deleteDraft(1L);

        assertThat(count("SELECT count(*) FROM call WHERE id = 1")).isZero();
        // the cascade is the point: a draft's programmes cannot carry a decision
        assertThat(count("SELECT count(*) FROM call_study_program WHERE call_id = 1")).isZero();
        // and nothing else was touched
        assertThat(count("SELECT count(*) FROM call WHERE id = 2")).isEqualTo(1);
    }

    @Test
    void a_published_call_is_never_deleted() {
        assertThatThrownBy(() -> calls.deleteDraft(2L))
                .isInstanceOf(CallNotDeletableException.class)
                .satisfies(e -> assertThat(((CallNotDeletableException) e).isPublished()).isTrue());

        assertThat(count("SELECT count(*) FROM call WHERE id = 2")).isEqualTo(1);
    }

    @Test
    void the_database_refuses_a_published_call_even_without_the_service() {
        // V20 is the authority. Deleting straight through JDBC skips the service check and
        // still cannot remove the public instrument the whole procedure cites.
        assertThatThrownBy(() -> jdbc.update("DELETE FROM call WHERE id = 2"))
                .hasStackTraceContaining("has been published cannot be deleted");

        assertThat(count("SELECT count(*) FROM call WHERE id = 2")).isEqualTo(1);
    }

    @Test
    void a_draft_can_never_hold_a_candidature_in_the_first_place() {
        // This is what makes the cascade safe, and it is not something the delete has to
        // arrange: V1's enforce_submission_window refuses an application unless the конкурс is
        // PUBLISHED or ACTIVE, so deleting a draft cannot destroy anyone's candidature.
        jdbc.execute("""
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ана','Стојанова','ana@example.mk', DATE '1998-04-12','MK','NATIONAL_ID','1204998455011')
            """);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO application (candidate_id, call_study_program_id, application_code, status, submitted_at)
                VALUES (1, 1, 'INF-0001', 'SUBMITTED', now())
                """))
                .hasStackTraceContaining("cannot submit to a конкурс in status DRAFT");

        // so the draft deletes cleanly, with nothing to lose
        calls.deleteDraft(1L);
        assertThat(count("SELECT count(*) FROM call WHERE id = 1")).isZero();
    }

    @Test
    void a_published_call_with_candidatures_is_refused_by_the_foreign_key_as_well() {
        jdbc.execute("""
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ана','Стојанова','ana@example.mk', DATE '1998-04-12','MK','NATIONAL_ID','1204998455011');
            INSERT INTO application (candidate_id, call_study_program_id, application_code, status, submitted_at)
            VALUES (1, 2, 'INF-0002', 'SUBMITTED', now());
            """);

        // Two independent refusals now stand between a candidature and oblivion: V20 on the
        // status, and ON DELETE RESTRICT on the application itself.
        assertThatThrownBy(() -> calls.deleteDraft(2L))
                .isInstanceOf(CallNotDeletableException.class);
        assertThat(count("SELECT count(*) FROM application")).isEqualTo(1);
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
