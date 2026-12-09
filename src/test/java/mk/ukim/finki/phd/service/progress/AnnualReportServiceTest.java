package mk.ukim.finki.phd.service.progress;

import mk.ukim.finki.phd.service.enrollment.EnrollmentService;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.web.progress.AnnualReportForm;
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

/** Slice 7: annual progress reports (V26), against real PostgreSQL. */
@SpringBootTest
@Testcontainers
class AnnualReportServiceTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired AnnualReportService reports;
    @Autowired EnrollmentService enrollment;
    @Autowired JdbcTemplate jdbc;
    @Autowired mk.ukim.finki.phd.repository.progress.DoctoralAnnualReportRepository reportRepository;

    private Long studentId;

    /** Ана, enrolled the real way: договор, three signatures, ENROLLED. */
    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE doctoral_annual_report, application_status_change, doctoral_student,
                     study_contract_signature, study_contract, mentor_consent, call_study_program_mentor,
                     application, app_user, mentor, candidate, call_study_program, call, professor,
                     study_program RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Informatika','Informatics',3,180);
            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (1,'2030/2031','Call','Call','PUBLISHED',DATE '2030-03-01',DATE '2030-10-01',
                    TIMESTAMPTZ '2030-04-30 21:59Z',TIMESTAMPTZ '2030-05-15 10:00Z',
                    TIMESTAMPTZ '2030-05-25 21:59Z',TIMESTAMPTZ '2030-06-10 10:00Z',
                    TIMESTAMPTZ '2030-09-15 21:59Z','FINKI','Selection criteria');
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2');
            INSERT INTO professor (id, first_name, last_name, email) VALUES (1,'M','Mentor','m@example.mk');
            INSERT INTO mentor (id, professor_id) VALUES (1,1);
            INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1,1,5);
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ana','A','ana@example.mk',DATE '1998-04-12','MK','NATIONAL_ID','120');
            INSERT INTO app_user (username,password_hash,full_name,email,role,candidate_id,active)
            VALUES ('ana','x','Ana A','ana@example.mk','CANDIDATE',1,TRUE);
            -- V36: the раководител signs for their own programme; this one is assigned to it.
            -- V42 (RC.2): the dean signs as the dean.
            INSERT INTO app_user (username,password_hash,full_name,email,role,active)
            VALUES ('coordinator','x','Coordinator','coordinator@example.mk','COORDINATOR',TRUE),
                   ('dekan','x','Декан','dekan@finki.mk','DEAN',TRUE);
            INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by)
            SELECT id, 1, 'test' FROM app_user WHERE username = 'coordinator';
            INSERT INTO application (id,candidate_id,call_study_program_id,application_code,status,submitted_at,proposed_mentor_id)
            VALUES (1,1,1,'INF-0001','FINAL_ACCEPTED',now(),1);
            INSERT INTO mentor_consent (application_id,mentor_id,stage,granted) VALUES (1,1,'FINAL',TRUE);
            """);
        enrollment.generateContract(1L, "ana", null);
        enrollment.sign(1L, ActorRole.CANDIDATE, "ana");
        enrollment.sign(1L, ActorRole.COORDINATOR, "coordinator");
        enrollment.sign(1L, ActorRole.DEAN, "dekan");
        studentId = enrollment.enroll(1L, "ana").getId();
    }

    private AnnualReportForm form(String researchProgress) {
        AnnualReportForm f = new AnnualReportForm();
        f.setStudentId(studentId);
        f.setAcademicYear("2030/2031");
        f.setResearchProgress(researchProgress);
        f.setCompletedWork("work");
        f.setNextYearPlan("plan");
        return f;
    }

    /** A double-submitted or back-buttoned "create" must not swallow what was typed the second time. */
    @Test
    void creating_the_same_years_report_again_keeps_the_new_text() {
        reports.saveDraft(null, form("first"), "ana");

        var report = reports.saveDraft(null, form("second"), "ana");

        assertThat(report.getResearchProgress()).isEqualTo("second");
    }

    @Test
    void creating_again_over_a_submitted_report_is_refused() {
        var report = reports.saveDraft(null, form("first"), "ana");
        reports.submit(report.getId(), "ana");

        assertThatThrownBy(() -> reports.saveDraft(null, form("second"), "ana"))
                .hasMessage("annual.error.notEditable");
    }

    /** TX.13: the mentor's feedback and the student's draft save must not overwrite each other. */
    @Test
    void two_edits_of_a_report_from_the_same_stale_copy_cannot_both_be_saved() {
        Long id = reports.saveDraft(null, form("first"), "ana").getId();
        var mine = reportRepository.findById(id).orElseThrow();
        var theirs = reportRepository.findById(id).orElseThrow();

        theirs.setResearchProgress("their edit");
        reportRepository.save(theirs);
        mine.setResearchProgress("my edit, made from the state before theirs");

        assertThatThrownBy(() -> reportRepository.save(mine))
                .isInstanceOf(org.springframework.dao.OptimisticLockingFailureException.class);
        assertThat(reportRepository.findById(id).orElseThrow().getResearchProgress()).isEqualTo("their edit");
    }

    /**
     * TX.17: deleting a report cascades to its conferences, and V26's
     * conference_report_editable_guard read the parent's status during that cascade — by
     * then the report is gone, so it found nothing and refused. No report with a conference
     * could be deleted at all, a DRAFT included. Latent: nothing deletes reports yet.
     */
    @Test
    void deleting_a_report_takes_its_conferences_with_it() {
        var report = reports.saveDraft(null, form("first"), "ana");
        addConference(report.getId());

        jdbc.update("DELETE FROM doctoral_annual_report WHERE id = ?", report.getId());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM student_conference_participation",
                Integer.class)).isZero();
    }

    /** What the guard is for still holds: a submitted report's conferences are frozen. */
    @Test
    void a_conference_of_a_submitted_report_still_cannot_be_removed_on_its_own() {
        var report = reports.saveDraft(null, form("first"), "ana");
        addConference(report.getId());
        reports.submit(report.getId(), "ana");

        assertThatThrownBy(() -> jdbc.update(
                "DELETE FROM student_conference_participation WHERE annual_report_id = ?", report.getId()))
                .hasMessageContaining("only be changed while its report is editable");
    }

    private void addConference(long reportId) {
        jdbc.update("""
                INSERT INTO student_conference_participation
                    (annual_report_id, event_name, event_start, event_end, participation_role)
                VALUES (?, 'ICT Innovations', DATE '2030-09-20', DATE '2030-09-22', 'PRESENTER')
                """, reportId);
    }
}
