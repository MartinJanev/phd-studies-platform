package mk.ukim.finki.phd.service.enrollment;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository.NewPayment;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The student file through the real guards: payments (PSF-74, V81), course results (RC.17b, V82), the
 * student's overview (PSF-72) and homepage reminders (PSF-75).
 * Марко and Ива are enrolled in INF in semester I, each with signed Етика (3 ECTS) and Методологија;
 * sluzba is the служба, koordinator a coordinator who keeps no records.
 */
@SpringBootTest
@Testcontainers
class StudentRecordsServiceTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired StudentRecordsService records;
    @Autowired ErrorKeys errorKeys;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    static final ActorRole OFFICE = ActorRole.valueOf("ADMIN_OFFICE");
    static final ActorRole COORDINATOR = ActorRole.valueOf("COORDINATOR");

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE activity_submission, activity_event, course_attempt, student_course_enrolment, student_payment, doctoral_student, application_status_change, application, app_user,
                     candidate, call_study_program, call, study_program, mentor, professor RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
                (1, 'INF', 'Информатика', 'Informatics', 3, 180);
            INSERT INTO professor (id, first_name, last_name, email, title) VALUES (1, 'Ана', 'А', 'a@finki.mk', 'проф. д-р');
            INSERT INTO mentor (id, professor_id) VALUES (1, 1);
            INSERT INTO course (id, code, name, ects, catalogue, mandatory, semester_min, semester_max) VALUES
                (901, 'T-1', 'Етика', 3, 'CORE', TRUE, 1, 1), (902, 'T-2', 'Методологија', 3, 'CORE', TRUE, 1, 1)
                ON CONFLICT (id) DO NOTHING;
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, active) VALUES
                (10, 'koordinator', 'x', 'Координатор', 'k@e.mk', 'COORDINATOR', TRUE),
                (11, 'sluzba', 'x', 'Служба', 's@e.mk', 'ADMIN_OFFICE', TRUE);
            """);
        // Enrolled earlier: the admission gates are not under test.
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.execute("""
            INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on, submission_deadline,
                              preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
            VALUES (1, '2097/2098', 'Конкурс', 'Call', 'DRAFT', DATE '2097-10-01', TIMESTAMPTZ '2097-04-30 21:59Z',
                    TIMESTAMPTZ '2097-05-15 10:00Z', TIMESTAMPTZ '2097-05-25 21:59Z', TIMESTAMPTZ '2097-06-10 10:00Z',
                    TIMESTAMPTZ '2097-09-15 21:59Z');
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1, 1, 1, 10, 60000, 300, 360, 8.00, 'B2');
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1, 'Марко', 'Николов', 'm@e.mk', DATE '1997-09-03', 'MK', 'NATIONAL_ID', '1'),
                   (2, 'Ива', 'Ивановска', 'i@e.mk', DATE '1996-02-03', 'MK', 'NATIONAL_ID', '2');
            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at,
                                     proposed_mentor_id)
            VALUES (1, 1, 1, 'INF-1', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00Z', 1),
                   (2, 2, 1, 'INF-2', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00Z', 1);
            INSERT INTO doctoral_student (id, application_id, matriculation_number, current_semester)
            VALUES (1, 1, 'M-1', 1), (2, 2, 'M-2', 1);
            INSERT INTO student_course_enrolment (id, application_id, course_id, semester, academic_year, selected_by,
                                                  signed_by, signed_at) VALUES
                (11, 1, 901, 1, '2097/2098', 'ana', 'ana', now()), (12, 1, 902, 1, '2097/2098', 'ana', 'ana', now()),
                (21, 2, 901, 1, '2097/2098', 'ana', 'ana', now());
            """);
        });
        jdbc.execute("""
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, candidate_id, active) VALUES
                (1, 'marko', 'x', 'Марко', 'm@e.mk', 'CANDIDATE', 1, TRUE),
                (2, 'iva', 'x', 'Ива', 'i@e.mk', 'CANDIDATE', 2, TRUE);
            """);
    }

    static NewPayment fee(int semester, String reference, LocalDate paidOn) {
        return new NewPayment("SEMESTER_FEE", (short) semester, "  ", new BigDecimal("30000"), " mkd ", paidOn, " " + reference);
    }

    @Test
    void the_office_records_a_payment_and_only_its_student_sees_it() {
        records.recordPayment(1, fee(1, "UP-1", LocalDate.of(2026, 10, 1)), OFFICE, "sluzba");
        records.recordPayment(1, new NewPayment("OTHER", null, "Пријава на тема", new BigDecimal("1500"), "EUR",
                LocalDate.of(2026, 11, 2), "UP-2"), OFFICE, "sluzba");

        assertThat(records.myPayments("marko")).extracting(p -> p.reference())
                .as("most recent first").containsExactly("UP-2", "UP-1");
        var first = records.myPayments("marko").get(1);
        assertThat(first.currency()).isEqualTo("MKD");
        assertThat(first.description()).isNull();
        assertThat(first.recordedBy()).isEqualTo("sluzba");
        assertThat(records.myPayments("iva")).as("another student's history").isEmpty();
        assertThat(records.myPayments("sluzba")).isEmpty();
    }

    @Test
    void a_role_that_keeps_no_payments_is_refused_with_its_own_message() {
        assertThat(records.keptBy(OFFICE)).contains("PAYMENT");
        assertThat(records.keptBy(COORDINATOR)).isEmpty();
        assertThatThrownBy(() -> records.recordPayment(1, fee(1, "UP-1", LocalDate.of(2026, 10, 1)), COORDINATOR, "koordinator"))
                .satisfies(e -> assertThat(errorKeys.of(e, "fallback")).isEqualTo("constraint.student_payment_recorder"));
        assertThatThrownBy(() -> records.recordPayment(1, fee(1, "UP-1", LocalDate.now().plusDays(1)), OFFICE, "sluzba"))
                .satisfies(e -> assertThat(errorKeys.of(e, "fallback")).isEqualTo("constraint.student_payment_paid_on"));
        assertThat(records.myPayments("marko")).isEmpty();
    }

    String keyOf(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            return errorKeys.of(e, "fallback");
        }
        return "accepted";
    }

    void moveToSemester(int semester) {
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.update("UPDATE doctoral_student SET current_semester = ? WHERE id = 1", semester);
        });
    }

    @Test
    void a_course_not_completed_is_enrolled_again_later_and_passed_once() {
        records.recordResult(1, 11, "NOT_COMPLETED", (short) 9, " ЗАП-1 ", OFFICE, "sluzba");
        var ethics = records.courses(1).get(0);
        assertThat(ethics.state()).isEqualTo("NOT_COMPLETED");
        assertThat(ethics.last().grade()).as("a course not completed has no grade").isNull();
        assertThat(ethics.last().recordRef()).isEqualTo("ЗАП-1");

        assertThat(keyOf(() -> records.reenrol(1, 11, OFFICE, "sluzba")))
                .as("Art. 74(2): in a later semester").isEqualTo("constraint.course_attempt_sequence");
        moveToSemester(2);
        records.reenrol(1, 11, OFFICE, "sluzba");
        assertThat(records.courses(1).get(0).state()).isEqualTo("ENROLLED");

        records.recordResult(1, 11, "PASSED", (short) 9, "ЗАП-2", OFFICE, "sluzba");
        ethics = records.courses(1).get(0);
        assertThat(ethics.attempts()).extracting(a -> a.attemptNo() + ":" + a.studySemester() + ":" + a.outcome())
                .containsExactly("1:1:NOT_COMPLETED", "2:2:PASSED");
        assertThat(ethics.last().grade()).isEqualTo((short) 9);
        assertThat(ethics.last().ectsEarned()).isEqualByComparingTo("3");
        assertThat(keyOf(() -> records.recordResult(1, 11, "PASSED", (short) 10, "ЗАП-3", OFFICE, "sluzba")))
                .as("a pass counts once").isEqualTo("constraint.course_attempt_sequence");
        assertThat(records.courses(1).get(1).state()).as("Методологија is untouched").isEqualTo("NONE");
    }

    @Test
    void results_are_recorded_only_for_this_students_subjects_by_a_record_keeper() {
        assertThatThrownBy(() -> records.recordResult(1, 21, "PASSED", (short) 8, "ЗАП-1", OFFICE, "sluzba"))
                .as("Ива's subject through Марко's file").isInstanceOf(IllegalArgumentException.class);
        assertThat(keyOf(() -> records.recordResult(1, 11, "ENROLLED", null, "ЗАП-1", OFFICE, "sluzba")))
                .isEqualTo("records.error.result");
        assertThat(keyOf(() -> records.recordResult(1, 11, "PASSED", (short) 8, "ЗАП-1", COORDINATOR, "koordinator")))
                .isEqualTo("constraint.course_attempt_recorder");
        assertThat(keyOf(() -> records.recordResult(1, 11, "PASSED", null, "ЗАП-1", OFFICE, "sluzba")))
                .isEqualTo("constraint.course_attempt_passed_ck");
        assertThat(records.courses(1)).allSatisfy(c -> assertThat(c.attempts()).isEmpty());
        assertThat(records.courses(2)).extracting(c -> c.name()).containsExactly("Етика");
    }

    @Test
    void the_overview_counts_only_what_was_passed_and_each_obligation_once() {
        records.recordResult(1, 11, "PASSED", (short) 8, "ЗАП-1", OFFICE, "sluzba");
        // КОНФ-1 failed, then passed at a later conference; СЕМ-1 reviewed but without its outcome yet.
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.execute("""
                INSERT INTO activity_event (id, definition_id, academic_year)
                SELECT 100 + ordinal + (CASE kind WHEN 'SEMINAR' THEN 10 ELSE 0 END), id, '2098/2099'
                  FROM activity_definition WHERE code IN ('КОНФ-1', 'СЕМ-1');
                INSERT INTO activity_event (id, definition_id, academic_year)
                SELECT 201, id, '2099/2100' FROM activity_definition WHERE code = 'КОНФ-1';
                INSERT INTO activity_submission (id, doctoral_student_id, event_id, definition_id, title, status)
                SELECT v.id, 1, v.event, e.definition_id, 'Труд', v.status
                  FROM (VALUES (1, 101, 'NOT_PASSED'), (2, 201, 'PASSED'), (3, 111, 'REVIEWED')) v (id, event, status)
                  JOIN activity_event e ON e.id = v.event;
                """);
        });

        var studies = records.myStudies("marko");
        assertThat(studies).hasSize(1);
        var marko = studies.get(0);
        assertThat(marko.student().totalEcts()).isEqualByComparingTo("180");
        assertThat(marko.courses()).extracting(c -> c.name() + ":" + c.state())
                .containsExactly("Етика:PASSED", "Методологија:NONE");
        assertThat(marko.activities()).extracting(a -> a.code() + ":" + a.state())
                .contains("КОНФ-1:DONE", "СЕМ-1:IN_PROGRESS", "КОНФ-2:OUTSTANDING", "СЕМ-2:OUTSTANDING");
        assertThat(marko.activities()).filteredOn(a -> a.code().equals("КОНФ-1")).singleElement()
                .satisfies(a -> assertThat(a.submissionId()).as("the pass, not the failed attempt").isEqualTo(2L));
        assertThat(marko.earned()).as("Етика 3 + КОНФ-1 4; the reviewed seminar earns nothing yet")
                .isEqualByComparingTo("7");

        var iva = records.myStudies("iva").get(0);
        assertThat(iva.student().name()).isEqualTo("Ива Ивановска");
        assertThat(iva.activities()).allSatisfy(a -> assertThat(a.state()).isEqualTo("OUTSTANDING"));
        assertThat(iva.earned()).isEqualByComparingTo("0");
        assertThat(records.myStudies("sluzba")).isEmpty();
    }

    List<String> remindersOf(String username) {
        return records.reminders(username).values().stream().flatMap(List::stream)
                .map(r -> r.studentId() + ":" + r.kind() + ":" + (r.kind().equals("FEE") ? r.semester() : r.course()))
                .toList();
    }

    @Test
    void each_reminder_disappears_once_the_office_records_what_it_asks_for() {
        assertThat(remindersOf("marko")).containsExactly("1:FEE:1");
        assertThat(remindersOf("iva")).as("each sees only their own").containsExactly("2:FEE:1");

        records.recordPayment(1, new NewPayment("OTHER", (short) 1, "Друго", BigDecimal.TEN, "MKD",
                LocalDate.of(2026, 10, 1), "UP-0"), OFFICE, "sluzba");
        assertThat(remindersOf("marko")).as("another payment is not the tuition").containsExactly("1:FEE:1");
        records.recordPayment(1, fee(1, "UP-1", LocalDate.of(2026, 10, 1)), OFFICE, "sluzba");
        assertThat(remindersOf("marko")).isEmpty();

        records.recordResult(1, 11, "NOT_COMPLETED", null, "ЗАП-1", OFFICE, "sluzba");
        assertThat(remindersOf("marko")).containsExactly("1:REENROL:T-1 Етика");
        moveToSemester(2);
        assertThat(remindersOf("marko")).as("a new semester, a new tuition; no duplicates")
                .containsExactly("1:FEE:2", "1:REENROL:T-1 Етика");
        records.reenrol(1, 11, OFFICE, "sluzba");
        records.recordPayment(1, fee(2, "UP-2", LocalDate.of(2026, 10, 1)), OFFICE, "sluzba");
        assertThat(remindersOf("marko")).isEmpty();
        assertThat(remindersOf("iva")).containsExactly("2:FEE:1");
        assertThat(remindersOf("sluzba")).isEmpty();
    }

    @Test
    void a_student_on_hold_is_not_reminded() {
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.update("UPDATE doctoral_student SET academic_status = 'ON_HOLD' WHERE id = 2");
        });
        assertThat(remindersOf("iva")).isEmpty();
    }

    @Test
    void an_unknown_student_is_not_found() {
        assertThatThrownBy(() -> records.recordPayment(99, fee(1, "UP-1", LocalDate.of(2026, 10, 1)), OFFICE, "sluzba"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
