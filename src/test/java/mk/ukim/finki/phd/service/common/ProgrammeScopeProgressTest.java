package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.StudentEndReason;
import mk.ukim.finki.phd.service.admission.AdministrativeReviewService;
import mk.ukim.finki.phd.service.progress.AnnualReportService;
import mk.ukim.finki.phd.service.progress.StudentStatusService;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * TX.22 / V37 — the programme scope of V36, carried to the rest of what a координатор
 * reaches: the годишни извештаи ({@code /reports}), the status of a student
 * ({@code /students}) and the paperwork gate ({@code /review}).
 *
 * <pre>
 *   Информатика (1)  student 1, report 1, application 3 (SUBMITTED, document 1)   k.inf
 *   КНИ         (2)  student 2, report 2, application 4 (SUBMITTED, document 2)   k.kni
 * </pre>
 * {@code k.none} is a координатор with nothing assigned; {@code sovet} and {@code sluzba}
 * are not programme-scoped.
 */
@SpringBootTest
@Testcontainers
class ProgrammeScopeProgressTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    private static final ActorRole COORDINATOR = ActorRole.COORDINATOR;
    private static final ActorRole COUNCIL = ActorRole.SP_COUNCIL;
    private static final ActorRole OFFICE = ActorRole.ADMIN_OFFICE;
    private static final long INF = 1L, KNI = 2L;          // students and their reports
    private static final long INF_APP = 3L, KNI_APP = 4L;  // at the paperwork gate

    @Autowired AnnualReportService reports;
    @Autowired StudentStatusService statuses;
    @Autowired AdministrativeReviewService review;
    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE doctoral_annual_report, doctoral_student_status_change, doctoral_student_deadline_extension,
                     doctoral_student_hold, application_document, application_status_change, doctoral_student,
                     mentor_consent, call_study_program_mentor, application, app_user, mentor, candidate,
                     call_study_program, call, professor, study_program RESTART IDENTITY CASCADE
            """);
        // Enrolled students and reports already approved by the mentor: the admission gates
        // and the report's earlier steps are not under test, so the rows are placed with
        // triggers off, for this transaction only. V37's guards run in every test below.
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Informatika','Informatics',3,180), (2,'KNI','KNI','CSE',3,180);
            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (1,'2024/2025','Call','Call','PUBLISHED',DATE '2024-03-01',DATE '2024-10-01',
                    TIMESTAMPTZ '2024-04-30 21:59Z',TIMESTAMPTZ '2024-05-15 10:00Z',
                    TIMESTAMPTZ '2024-05-25 21:59Z',TIMESTAMPTZ '2024-06-10 10:00Z',
                    TIMESTAMPTZ '2024-09-15 21:59Z','FINKI','Criteria');
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2'), (2,1,2,10,60000,300,360,8.00,'B2');
            INSERT INTO professor (id, first_name, last_name, email) VALUES (1,'M','Mentor','m@example.mk');
            INSERT INTO mentor (id, professor_id) VALUES (1,1);
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ana','A','ana@example.mk',DATE '1998-04-12','MK','NATIONAL_ID','120'),
                   (2,'Bojan','B','bojan@example.mk',DATE '1997-01-01','MK','NATIONAL_ID','130'),
                   (3,'Vera','V','vera@example.mk',DATE '1996-01-01','MK','NATIONAL_ID','140'),
                   (4,'Goran','G','goran@example.mk',DATE '1995-01-01','MK','NATIONAL_ID','150');
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, active)
            VALUES (1,'k.inf','x','K INF','k.inf@example.mk','COORDINATOR',TRUE),
                   (2,'k.kni','x','K KNI','k.kni@example.mk','COORDINATOR',TRUE),
                   (3,'k.none','x','K none','k.none@example.mk','COORDINATOR',TRUE);
            INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by)
            VALUES (1,1,'test'), (2,2,'test');
            INSERT INTO application (id,candidate_id,call_study_program_id,application_code,status,submitted_at,proposed_mentor_id)
            VALUES (1,1,1,'INF-0001','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',1),
                   (2,2,2,'KNI-0002','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',1),
                   (3,3,1,'INF-0003','SUBMITTED',TIMESTAMPTZ '2024-04-21 10:00Z',NULL),
                   (4,4,2,'KNI-0004','SUBMITTED',TIMESTAMPTZ '2024-04-22 10:00Z',NULL);
            INSERT INTO doctoral_student (id, application_id, matriculation_number)
            VALUES (1,1,'M-2024-001'), (2,2,'M-2024-002');
            INSERT INTO doctoral_annual_report (id, doctoral_student_id, academic_year, research_progress,
                                                completed_work, next_year_plan, status, submitted_at)
            VALUES (1,1,'2024/2025','p','w','n','SUPERVISOR_APPROVED',now()),
                   (2,2,'2024/2025','p','w','n','SUPERVISOR_APPROVED',now());
            INSERT INTO application_document (id, application_id, document_type_code, file_name, content_type, storage_ref)
            VALUES (1,3,'CV','cv.pdf','application/pdf','none://1'),
                   (2,4,'CV','cv.pdf','application/pdf','none://2');
            """);
        });
    }

    // ---- /reports: годишни извештаи ---------------------------------------------

    @Test
    void a_coordinator_sees_only_the_reports_of_their_own_programme() {
        assertThat(reports.reportsForProgramme(null, COORDINATOR, "k.inf"))
                .extracting(r -> r.getId()).containsExactly(INF);
        assertThat(reports.reportsForProgramme("2024/2025", COORDINATOR, "k.kni"))
                .extracting(r -> r.getId()).containsExactly(KNI);
        assertThat(reports.reportsForProgramme(null, COORDINATOR, "k.none")).isEmpty();

        assertThat(reports.reportForProgramme(INF, COORDINATOR, "k.inf").getId()).isEqualTo(INF);
        assertThatThrownBy(() -> reports.reportForProgramme(KNI, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> reports.conferencesForProgramme(KNI, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void the_council_sees_and_decides_the_reports_of_every_programme() {
        // SP_COUNCIL is not programme-scoped (actor_role.programme_scoped, open question #9)
        assertThat(reports.reportsForProgramme(null, COUNCIL, "sovet")).hasSize(2);

        reports.decide(KNI, COUNCIL, "sovet", true, null);
        assertThat(reportStatus(KNI)).isEqualTo("APPROVED");
    }

    /**
     * Open question #14 is the professor's. If the answer gives the decision back to the
     * координатор, V74 promises that is a row: the same code then lets them decide, and only
     * for their own programme.
     */
    @Test
    void if_the_decision_is_given_to_the_coordinator_it_stays_inside_their_programme() {
        withTheDecisionGivenToTheCoordinator(() -> {
            assertThatThrownBy(() -> reports.decide(KNI, COORDINATOR, "k.inf", true, null))
                    .isInstanceOf(AccessDeniedException.class);
            assertThat(reportStatus(KNI)).isEqualTo("SUPERVISOR_APPROVED");

            assertThat(reports.mayDecide(KNI, COORDINATOR, "k.kni")).isTrue();
            assertThat(reports.mayDecide(KNI, COUNCIL, "sovet")).isFalse();
            reports.decide(KNI, COORDINATOR, "k.kni", true, null);
            assertThat(reportStatus(KNI)).isEqualTo("APPROVED");
        });
    }

    /** V37 {@code doctoral_annual_report_programme_scope_tg} — underneath the service. */
    @Test
    void the_database_refuses_a_report_review_by_a_coordinator_of_another_programme() {
        for (String outsider : new String[]{"k.inf", "k.none", "not-an-account"}) {
            assertThatThrownBy(() -> asActor("app.actor_role", "app.actor_user", outsider,
                    "UPDATE doctoral_annual_report SET status = 'APPROVED' WHERE id = 2"))
                    .hasStackTraceContaining("is not assigned to the study programme of annual report");
        }
        assertThat(reportStatus(KNI)).isEqualTo("SUPERVISOR_APPROVED");

        withTheDecisionGivenToTheCoordinator(() -> asActor("app.actor_role", "app.actor_user", "k.kni",
                "UPDATE doctoral_annual_report SET status = 'APPROVED' WHERE id = 2"));
        assertThat(reportStatus(KNI)).isEqualTo("APPROVED");
    }

    // ---- /students: статус на студент --------------------------------------------

    @Test
    void a_coordinator_sees_only_the_students_of_their_own_programme() {
        assertThat(statuses.students(COORDINATOR, "k.inf")).extracting(o -> o.student().getId()).containsExactly(INF);
        assertThat(statuses.students(COORDINATOR, "k.none")).isEmpty();
        assertThat(statuses.students(COUNCIL, "sovet")).hasSize(2);

        assertThat(statuses.detail(INF, COORDINATOR, "k.inf").overview().student().getId()).isEqualTo(INF);
        assertThatThrownBy(() -> statuses.detail(KNI, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void a_coordinator_changes_the_status_only_of_their_own_students() {
        assertThatThrownBy(() -> statuses.interrupt(KNI, "no semester", COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> statuses.end(KNI, StudentEndReason.BY_LAW, "withdrew", COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        // an extension carries no role in the database — the service is the only guard
        assertThatThrownBy(() -> statuses.extendDeadline(KNI, 6, "02-1", COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(studentStatus(KNI)).isEqualTo("ENROLLED_DOCTORAL");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM doctoral_student_deadline_extension", Integer.class))
                .isZero();

        statuses.interrupt(KNI, "no semester", COORDINATOR, "k.kni");
        assertThat(studentStatus(KNI)).isEqualTo("INTERRUPTED");
    }

    /** V37 {@code doctoral_student_programme_scope_tg} — underneath the service. */
    @Test
    void the_database_refuses_a_student_status_change_by_a_coordinator_of_another_programme() {
        for (String outsider : new String[]{"k.inf", "k.none", "not-an-account"}) {
            assertThatThrownBy(() -> asActor("app.actor_role", "app.actor_user", outsider,
                    "UPDATE doctoral_student SET academic_status = 'INTERRUPTED' WHERE id = 2"))
                    .hasStackTraceContaining("is not assigned to the study programme of student");
        }
        assertThat(studentStatus(KNI)).isEqualTo("ENROLLED_DOCTORAL");

        asActor("app.actor_role", "app.actor_user", "k.kni",
                "UPDATE doctoral_student SET academic_status = 'INTERRUPTED' WHERE id = 2");
        assertThat(studentStatus(KNI)).isEqualTo("INTERRUPTED");
    }

    // ---- /review: the paperwork gate ----------------------------------------------

    @Test
    void a_coordinator_sees_only_their_own_programme_at_the_paperwork_gate() {
        assertThat(review.submittedApplications(COORDINATOR, "k.inf"))
                .extracting(a -> a.getId()).containsExactly(INF_APP);
        assertThat(review.submittedApplications(COORDINATOR, "k.none")).isEmpty();
        // the служба checks the documents of every programme — it is not scoped
        assertThat(review.submittedApplications(OFFICE, "sluzba")).hasSize(2);

        assertThat(review.applicationDetail(INF_APP, COORDINATOR, "k.inf").getId()).isEqualTo(INF_APP);
        assertThatThrownBy(() -> review.applicationDetail(KNI_APP, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> review.priorEducation(KNI_APP, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> review.requiredDocuments(KNI_APP, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(review.requiredDocuments(KNI_APP, OFFICE, "sluzba")).isNotEmpty();
    }

    @Test
    void a_document_is_as_reachable_as_its_application() {
        // /review/documents/{id} takes a bare document id, so it is checked on its own
        assertThatThrownBy(() -> review.download(2L, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> review.download(1L, COORDINATOR, "k.none"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void a_coordinator_cannot_move_another_programmes_application_through_the_gate() {
        assertThatThrownBy(() -> review.passToAcademicReview(KNI_APP, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> review.rejectIncompleteDocuments(KNI_APP, COORDINATOR, "k.inf", "нема CV"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(jdbc.queryForObject("SELECT status FROM application WHERE id = 4", String.class))
                .isEqualTo("SUBMITTED");
    }

    /** The UPDATE V74's header gives for that answer, undone afterwards. */
    private void withTheDecisionGivenToTheCoordinator(Runnable test) {
        String move = "UPDATE annual_report_allowed_transition SET actor_role = ? WHERE actor_role = ?";
        assertThat(jdbc.update(move, "COORDINATOR", "SP_COUNCIL")).isEqualTo(2);
        try {
            test.run();
        } finally {
            jdbc.update(move, "SP_COUNCIL", "COORDINATOR");
        }
    }

    private void asActor(String roleKey, String userKey, String username, String update) {
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.queryForObject("SELECT set_config(?, 'COORDINATOR', true)", String.class, roleKey);
            jdbc.queryForObject("SELECT set_config(?, ?, true)", String.class, userKey, username);
            jdbc.update(update);
        });
    }

    private String reportStatus(long id) {
        return jdbc.queryForObject("SELECT status FROM doctoral_annual_report WHERE id = ?", String.class, id);
    }

    private String studentStatus(long id) {
        return jdbc.queryForObject("SELECT academic_status FROM doctoral_student WHERE id = ?", String.class, id);
    }
}
