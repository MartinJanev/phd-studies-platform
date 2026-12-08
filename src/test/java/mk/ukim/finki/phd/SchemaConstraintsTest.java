package mk.ukim.finki.phd;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Ports the headline assertions from {@code src/test/resources/db/V1_constraint_tests.sql}
 * into JUnit 5 + Testcontainers, per the project's testing mandate. Runs against a real
 * PostgreSQL 17 because we assert PG-level constraint behaviour, which H2 cannot reproduce.
 *
 * <p>This is the pattern, not the full port — the remaining ~36 assertions from the SQL
 * file move over the same way. Flyway applies V1 on context start; each test then drives
 * a violating statement and asserts the database rejects it.
 */
@SpringBootTest
@Testcontainers
class SchemaConstraintsTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    JdbcTemplate jdbc;

    /**
     * Testcontainers reuses one container for the whole class, so each test starts from
     * a clean slate. Flyway's own history table is left untouched — only our tables are
     * cleared, and the explicit ids in seed() are then collision-free.
     */
    @BeforeEach
    void clean() {
        jdbc.execute("""
            TRUNCATE application, prior_education, call_study_program, candidate, call, study_program
            RESTART IDENTITY CASCADE
            """);
    }

    /** One published конкурс with both FINKI programmes, and one candidate. */
    private void seed() {
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
              (1, 'INF', 'Информатика', 'Informatics', 3, 180),
              (2, 'KNI', 'Компјутерски науки и инженерство', 'Computer Science and Engineering', 3, 180);

            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, selection_criteria)
            VALUES (1, '2026/2027', 'Конкурс', 'Call', 'PUBLISHED', DATE '2026-03-01', DATE '2026-10-01',
                    TIMESTAMPTZ '2026-04-30 23:59:59+02', TIMESTAMPTZ '2026-05-15 12:00:00+02',
                    TIMESTAMPTZ '2026-05-25 23:59:59+02', TIMESTAMPTZ '2026-06-10 12:00:00+02',
                    TIMESTAMPTZ '2026-09-15 23:59:59+02', 'Просек и релевантност на истражувачкиот интерес.');

            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, gpa_min_exception, english_level_min,
                                            gpa_exception_conditions)
            VALUES (1, 1, 1, 10, 60000.00, 300, 360, 8.00, 7.50, 'B2', 'Објавен научен труд од областа.'),
                   (2, 1, 2, 15, 60000.00, 300, 360, 8.00, NULL, 'B2', NULL);

            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1, 'Ана', 'Стојанова', 'ana@example.mk', DATE '1998-04-12', 'MK', 'NATIONAL_ID', '1204998455012');
            """);
    }

    @Test
    void migration_created_all_admissions_tables() {
        Integer n = jdbc.queryForObject("""
            SELECT count(*) FROM information_schema.tables
            WHERE table_schema = 'public'
              AND table_name IN ('study_program','call','call_study_program',
                                 'candidate','application','prior_education')
            """, Integer.class);
        assertThat(n).isEqualTo(6);
    }

    @Test
    void duplicate_application_code_is_rejected() {
        // Art. 26(3): шифра/код is the anonymisation key and must be globally unique.
        seed();
        jdbc.update("""
            INSERT INTO application (candidate_id, call_study_program_id, application_code, status, submitted_at)
            VALUES (1, 1, 'INF-2026-0001', 'SUBMITTED', TIMESTAMPTZ '2026-04-20 10:00:00+02')
            """);
        assertThatThrownBy(() -> jdbc.update("""
            INSERT INTO application (candidate_id, call_study_program_id, application_code, status, submitted_at)
            VALUES (1, 2, 'INF-2026-0001', 'SUBMITTED', TIMESTAMPTZ '2026-04-20 10:00:00+02')
            """)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void art21_gpa_is_per_cycle_not_a_combined_average() {
        // The finding that forces prior_education to be a child table: cycle I 7.90 +
        // cycle II 9.10 averages 8.50 (would pass gpa >= 8.00), but Art. 21 "посебно"
        // takes MIN = 7.90 and rejects. The schema must let us see BOTH numbers.
        seed();
        jdbc.update("""
            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
            VALUES (1, 1, 1, 'INF-2026-0001', 'SUBMITTED', TIMESTAMPTZ '2026-04-20 10:00:00+02')
            """);
        jdbc.execute("""
            INSERT INTO prior_education (application_id, kind, institution, program_name, ects, gpa, taught_in_english, completed_on) VALUES
              (1, 'FIRST_CYCLE',  'ФИНКИ', 'Информатика', 180, 7.90, false, DATE '2020-06-01'),
              (1, 'SECOND_CYCLE', 'ФИНКИ', 'Информатика', 120, 9.10, true,  DATE '2022-06-01')
            """);

        Double naiveAverage = jdbc.queryForObject(
                "SELECT avg(gpa) FROM prior_education WHERE application_id = 1", Double.class);
        Double worstCycle = jdbc.queryForObject(
                "SELECT min(gpa) FROM prior_education WHERE application_id = 1", Double.class);

        assertThat(naiveAverage).isGreaterThanOrEqualTo(8.00);  // a single gpa field would admit them
        assertThat(worstCycle).isLessThan(8.00);                // Art. 21 посебно rejects them
    }

    @Test
    void submission_after_the_deadline_is_rejected() {
        // Art. 30: deadlines live on the конкурс and are enforced by a trigger, because
        // a CHECK cannot reach across to the call table.
        seed();
        assertThatThrownBy(() -> jdbc.update("""
            INSERT INTO application (candidate_id, call_study_program_id, application_code, status, submitted_at)
            VALUES (1, 1, 'INF-2026-0009', 'SUBMITTED', TIMESTAMPTZ '2026-05-01 10:00:00+02')
            """)).isInstanceOf(Exception.class);
    }
}
