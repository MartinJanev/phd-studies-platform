package mk.ukim.finki.phd.service.enrollment;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RC.13b, Art. 37(3)-(4): Марко is enrolled with a signed selection under mentor 1.
 * The mentor applies the exact subjects approved by the совет together.
 */
@SpringBootTest
@Testcontainers
class SubjectChangeRequestServiceTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired SubjectChangeRequestService service;
    @Autowired SubjectEnrolmentService subjects;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    static final long APP = 1L;
    static final long DROPPED = 1001L;
    static final long ADDED = 1002L;
    static final long ALTERNATE = 1003L;
    static final long GENERIC = 1004L;
    long kept;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE subject_change_request_item, subject_change_request, student_course_enrolment,
                     doctoral_student, application_status_change, application, app_user, candidate,
                     call_study_program, call, study_program RESTART IDENTITY CASCADE
            """);
        kept = jdbc.queryForObject("SELECT min(id) FROM course WHERE mandatory AND active", Long.class);
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.execute("""
            DELETE FROM course_teacher WHERE course_id IN (1001, 1002, 1003, 1004);
            DELETE FROM course WHERE id IN (1001, 1002, 1003, 1004);
            INSERT INTO course (id, name, ects, catalogue, mandatory, semester_min, semester_max)
            VALUES (1001, 'Drop', 6, 'KNI', FALSE, 1, 1), (1002, 'Add', 6, 'KNI', FALSE, 1, 1),
                   (1003, 'Alternate', 6, 'KNI', FALSE, 1, 1), (1004, 'Generic', 6, 'GENERIC', FALSE, 1, 1);
            INSERT INTO course_teacher (course_id, professor_id)
            SELECT 1004, id FROM (SELECT id FROM professor ORDER BY id LIMIT 3) teachers;
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects, advanced_electives)
            VALUES (1, 'INF', 'Информатика', 'Informatics', 3, 180, 1);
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
                   (2, 'Бојан', 'Петров', 'b@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '2');
            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
            VALUES (1, 1, 1, 'INF-1', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00Z', 1);
            INSERT INTO doctoral_student (id, application_id, matriculation_number) VALUES (1, 1, 'M-1');
            """);
            jdbc.execute("""
                INSERT INTO student_course_enrolment (application_id, course_id, semester, academic_year, selected_by, signed_by, signed_at)
                SELECT 1, id, 1, '2097/2098', 'mentor', 'mentor', now()
                  FROM course WHERE (mandatory AND active) OR id IN (1001, 1004)
                """);
        });
        jdbc.execute("""
            INSERT INTO app_user (username, password_hash, full_name, email, role, candidate_id, active)
            VALUES ('student', 'x', 'Марко', 'm@e.mk', 'CANDIDATE', 1, TRUE),
                   ('bojan', 'x', 'Бојан', 'b@e.mk', 'CANDIDATE', 2, TRUE);
            INSERT INTO app_user (username, password_hash, full_name, email, role, mentor_id, active)
            VALUES ('mentor', 'x', 'Ментор', 'mentor@e.mk', 'MENTOR', 1, TRUE);
            """);
    }

    private long enrolment(long course) {
        return jdbc.queryForObject("SELECT id FROM student_course_enrolment WHERE application_id = 1 AND course_id = ?",
                Long.class, course);
    }

    @Test
    void an_approved_request_applies_exactly_its_subjects_once() {
        Long id = service.file(APP, "Предметот не е поврзан со темата.", "УПЛ-17", List.of(DROPPED), List.of(ADDED),
                ActorRole.MENTOR, "mentor");
        assertThat(service.awaitingDecision()).extracting(r -> r.getId()).containsExactly(id);
        service.decide(id, true, "Одобрено на седница.", ActorRole.SP_COUNCIL, "sovet");

        assertThat(service.forDecision(id).getAppliedAt()).isNull();
        assertThatThrownBy(() -> subjects.withdrawSignature(enrolment(DROPPED), "mentor"))
                .hasMessage("subject.error.enrolled-frozen");
        assertThatThrownBy(() -> subjects.addCourse(APP, ALTERNATE, (short) 1, "mentor"))
                .hasMessage("subject.error.enrolled-frozen");
        assertThatThrownBy(() -> subjects.applyApprovedChange(APP, id, List.of((short) 2), "mentor"))
                .hasMessage("subject.error.wrong-semester");
        assertThat(service.forDecision(id).getAppliedAt()).isNull();
        assertThat(signedCourseIds()).contains(DROPPED, kept, GENERIC).doesNotContain(ADDED);

        subjects.applyApprovedChange(APP, id, List.of((short) 1), "mentor");

        assertThat(signedCourseIds()).contains(ADDED, kept, GENERIC).doesNotContain(DROPPED, ALTERNATE);
        assertThat(service.forDecision(id)).satisfies(r -> {
            assertThat(r.getAppliedAt()).isNotNull();
            assertThat(r.getAppliedBy()).isEqualTo("mentor");
        });
        assertThatThrownBy(() -> subjects.applyApprovedChange(APP, id, List.of((short) 1), "mentor"))
                .hasMessage("subjectChange.error.notApplicable");
    }

    @Test
    void a_subject_unsign_recorded_by_v63_can_still_be_carried_out() {
        Long id = service.file(APP, "Промена.", null, List.of(DROPPED), List.of(ADDED), ActorRole.MENTOR, "mentor");
        service.decide(id, true, "Одобрено.", ActorRole.SP_COUNCIL, "sovet");
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.update("UPDATE student_course_enrolment SET signed_by = NULL, signed_at = NULL WHERE id = ?",
                    enrolment(DROPPED));
            jdbc.update("UPDATE subject_change_request_item SET legacy_released_at = now() WHERE request_id = ? AND action = 'DROP'",
                    id);
        });

        assertThat(service.forDecision(id).getAppliedAt()).isNull();
        subjects.applyApprovedChange(APP, id, List.of((short) 1), "mentor");
        assertThat(signedCourseIds()).contains(ADDED, kept).doesNotContain(DROPPED);
        assertThat(service.forDecision(id).getAppliedAt()).isNotNull();
    }

    private List<Long> signedCourseIds() {
        return jdbc.queryForList("SELECT course_id FROM student_course_enrolment WHERE application_id = 1 AND signed_at IS NOT NULL",
                Long.class);
    }

    @Test
    void a_rejected_request_releases_nothing() {
        Long id = service.file(APP, "Промена.", null, List.of(DROPPED), List.of(), ActorRole.CANDIDATE, "student");
        service.decide(id, false, "Нема основ.", ActorRole.SP_COUNCIL, "sovet");
        assertThatThrownBy(() -> subjects.withdrawSignature(enrolment(DROPPED), "mentor"))
                .hasMessage("subject.error.enrolled-frozen");
        assertThatThrownBy(() -> service.decide(id, true, "Сепак.", ActorRole.SP_COUNCIL, "sovet"))
                .hasMessage("subjectChange.error.decided");
    }

    @Test
    void only_the_council_decides() {
        Long id = service.file(APP, "Промена.", null, List.of(DROPPED), List.of(), ActorRole.MENTOR, "mentor");
        assertThatThrownBy(() -> service.decide(id, true, "Да.", ActorRole.COORDINATOR, "koordinator"))
                .hasStackTraceContaining("советот на студиската програма");
    }

    @Test
    void only_the_student_or_their_mentor_files_and_with_reasons_and_subjects() {
        assertThatThrownBy(() -> service.file(APP, "Промена.", null, List.of(DROPPED), List.of(), ActorRole.CANDIDATE, "bojan"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.file(APP, " ", null, List.of(DROPPED), List.of(), ActorRole.CANDIDATE, "student"))
                .hasMessage("subjectChange.error.rationaleRequired");
        assertThatThrownBy(() -> service.file(APP, "Промена.", null, List.of(), List.of(), ActorRole.CANDIDATE, "student"))
                .hasMessage("subjectChange.error.noSubjects");
        assertThat(service.enrolledApplicationOf("student")).contains(APP);
        assertThat(service.enrolledApplicationOf("bojan")).isEmpty();
    }
}
