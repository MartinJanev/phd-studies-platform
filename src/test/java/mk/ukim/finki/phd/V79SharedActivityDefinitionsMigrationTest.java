package mk.ukim.finki.phd;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V79 on a database that already has data in V58's shape: INF and KNI each with their own five
 * obligations, an INF КОНФ-1 that is OPEN and a KNI КОНФ-1 already PUBLISHED, each with a
 * submission. The fresh databases of the other tests never run V79's merge; a deployed one does.
 */
@Testcontainers
class V79SharedActivityDefinitionsMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Test
    void the_copies_of_each_obligation_become_one_and_the_events_and_submissions_follow() throws Exception {
        Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration").target("78").load().migrate();

        try (Connection c = connect(); Statement s = c.createStatement()) {
            // V58's trigger gives each programme its five obligations.
            s.execute("""
                INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
                    (1, 'INF', 'Информатика', 'Informatics', 3, 180),
                    (2, 'KNI', 'КНИ', 'CSE', 3, 180)""");
            assertThat(longOf(s, "SELECT count(*) FROM activity_definition")).isEqualTo(10);

            // The rest as it stands after the guards let it through: how it got there is not under test.
            s.execute("SET session_replication_role = replica");
            s.execute("""
                INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on, submission_deadline,
                                  preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
                VALUES (1, '2097/2098', 'Конкурс', 'Call', 'DRAFT', DATE '2097-10-01', TIMESTAMPTZ '2097-04-30 21:59Z',
                        TIMESTAMPTZ '2097-05-15 10:00Z', TIMESTAMPTZ '2097-05-25 21:59Z', TIMESTAMPTZ '2097-06-10 10:00Z',
                        TIMESTAMPTZ '2097-09-15 21:59Z');
                INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                                ects_min, ects_min_integrated, gpa_min, english_level_min)
                VALUES (1, 1, 1, 10, 60000, 300, 360, 8.00, 'B2'), (2, 1, 2, 10, 60000, 300, 360, 8.00, 'B2');
                INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                       identity_document_type, identity_document_number)
                VALUES (1, 'Ана', 'А', 'a@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '1'),
                       (2, 'Вера', 'В', 'v@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '2');
                INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
                VALUES (1, 1, 1, 'INF-1', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00Z'),
                       (2, 2, 2, 'KNI-1', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00Z');
                INSERT INTO doctoral_student (id, application_id, matriculation_number) VALUES (1, 1, 'M-1'), (2, 2, 'M-2');
                INSERT INTO activity_event (id, definition_id, academic_year, status, submission_deadline, held_on, venue)
                SELECT 11, id, '2098/2099', 'OPEN', TIMESTAMPTZ '2098-03-01 22:59Z', NULL, NULL
                  FROM activity_definition WHERE study_program_id = 1 AND code = 'КОНФ-1'
                UNION ALL
                SELECT 12, id, '2098/2099', 'PUBLISHED', TIMESTAMPTZ '2098-03-01 22:59Z',
                       TIMESTAMPTZ '2098-04-01 08:00Z', 'ФИНКИ'
                  FROM activity_definition WHERE study_program_id = 2 AND code = 'КОНФ-1';
                INSERT INTO activity_submission (id, doctoral_student_id, event_id, definition_id, title, status, agenda_position)
                SELECT 21, 1, e.id, e.definition_id, 'Ана', 'SUBMITTED', NULL FROM activity_event e WHERE e.id = 11
                UNION ALL
                SELECT 22, 2, e.id, e.definition_id, 'Вера', 'ACCEPTED', 1 FROM activity_event e WHERE e.id = 12""");
            s.execute("RESET session_replication_role");
            assertThat(longOf(s, "SELECT count(DISTINCT definition_id) FROM activity_event")).isEqualTo(2);
        }

        Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration").load().migrate();

        try (Connection c = connect(); Statement s = c.createStatement()) {
            assertThat(strings(s, "SELECT code FROM activity_definition ORDER BY semester"))
                    .as("one of each obligation, for every programme")
                    .containsExactly("КОНФ-1", "СЕМ-1", "КОНФ-2", "СЕМ-2", "КОНФ-3");
            assertThat(strings(s, """
                    SELECT e.id || ':' || d.code || ':' || e.status FROM activity_event e
                      JOIN activity_definition d ON d.id = e.definition_id ORDER BY e.id"""))
                    .as("both КОНФ-1 events are of the one КОНФ-1, and keep their status")
                    .containsExactly("11:КОНФ-1:OPEN", "12:КОНФ-1:PUBLISHED");
            assertThat(longOf(s, "SELECT count(DISTINCT definition_id) FROM activity_event")).isEqualTo(1);
            assertThat(longOf(s, """
                    SELECT count(*) FROM activity_submission s JOIN activity_event e ON e.id = s.event_id
                     WHERE s.definition_id = e.definition_id"""))
                    .as("the submissions follow their events (V66's ON UPDATE CASCADE)").isEqualTo(2);
            assertThat(strings(s, """
                    SELECT d.code || '>' || p.code FROM activity_definition d
                      JOIN activity_definition p ON p.id = d.prerequisite_definition_id ORDER BY d.semester"""))
                    .containsExactly("КОНФ-2>СЕМ-1", "КОНФ-3>СЕМ-2");
            assertThat(longOf(s, "SELECT count(*) FROM activity_event_status_change"))
                    .as("the merge is not a status change").isZero();

            s.execute("""
                INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
                VALUES (3, 'NEW', 'Нова', 'New', 3, 180)""");
            assertThat(longOf(s, "SELECT count(*) FROM activity_definition"))
                    .as("a new programme gets no copies of its own").isEqualTo(5);
        }
    }

    private static Connection connect() throws Exception {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private static long longOf(Statement s, String sql) throws Exception {
        try (ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static List<String> strings(Statement s, String sql) throws Exception {
        List<String> out = new ArrayList<>();
        try (ResultSet rs = s.executeQuery(sql)) {
            while (rs.next()) out.add(rs.getString(1));
        }
        return out;
    }
}
