package mk.ukim.finki.phd.service.progress;

import mk.ukim.finki.phd.model.progress.MentorReport;
import mk.ukim.finki.phd.service.common.AdminService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * TX.21: the mentor's written yearly report to the совет (Art. 47(1)), through V54's real guards.
 *
 * <p>Ana (student 1) and Bojan (student 2) were admitted under mentor 1 ({@code mentor1});
 * Vera (student 3) under mentor 2 ({@code mentor2}), and enrolled only in 2026.
 */
@SpringBootTest
@Testcontainers
class MentorReportServiceTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired MentorReportService service;
    @Autowired AdminService admin;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    private static final long ANA = 1L, BOJAN = 2L, VERA = 3L;
    private static final String YEAR = "2025/2026";

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE mentor_report, doctoral_annual_report, doctoral_student_status_change,
                     application_status_change, doctoral_student, mentor_consent, call_study_program_mentor,
                     application, app_user, mentor, candidate, call_study_program, call, professor,
                     study_program RESTART IDENTITY CASCADE
            """);
        // Students who enrolled earlier: the admission gates are not under test, so the rows
        // are placed with the triggers off for this transaction only. V54's guard is live.
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Informatika','Informatics',3,180);
            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (1,'2024/2025','Call','Call','PUBLISHED',DATE '2024-03-01',DATE '2024-10-01',
                    TIMESTAMPTZ '2024-04-30 21:59Z',TIMESTAMPTZ '2024-05-15 10:00Z',
                    TIMESTAMPTZ '2024-05-25 21:59Z',TIMESTAMPTZ '2024-06-10 10:00Z',
                    TIMESTAMPTZ '2024-09-15 21:59Z','FINKI','Criteria');
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2');
            INSERT INTO professor (id, first_name, last_name, email)
            VALUES (1,'Marija','Mentorska','m1@example.mk'), (2,'Petar','Drug','m2@example.mk');
            INSERT INTO mentor (id, professor_id) VALUES (1,1), (2,2);
            INSERT INTO app_user (username,password_hash,full_name,email,role,mentor_id,active)
            VALUES ('mentor1','x','Marija','m1@example.mk','MENTOR',1,TRUE),
                   ('mentor2','x','Petar','m2@example.mk','MENTOR',2,TRUE);
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ana','A','ana@example.mk',DATE '1998-04-12','MK','NATIONAL_ID','120'),
                   (2,'Bojan','B','bojan@example.mk',DATE '1997-01-01','MK','NATIONAL_ID','130'),
                   (3,'Vera','V','vera@example.mk',DATE '1996-01-01','MK','NATIONAL_ID','140');
            INSERT INTO application (id,candidate_id,call_study_program_id,application_code,status,submitted_at,proposed_mentor_id)
            VALUES (1,1,1,'INF-0001','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',1),
                   (2,2,1,'INF-0002','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',1),
                   (3,3,1,'INF-0003','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',2);
            INSERT INTO doctoral_student (id, application_id, matriculation_number, enrolled_at)
            VALUES (1,1,'M-001',TIMESTAMPTZ '2024-09-20 10:00Z'),
                   (2,2,'M-002',TIMESTAMPTZ '2024-09-20 10:00Z'),
                   (3,3,'M-003',TIMESTAMPTZ '2026-11-02 10:00Z');
            """);
        });
    }

    private MentorReport written(long student) {
        return service.saveDraft("mentor1", student, YEAR, "Работи редовно; објавен труд на конференција.");
    }

    // ---- Who writes it: the student's own mentor -------------------------------

    @Test
    void a_mentor_sees_the_students_admitted_under_them() {
        assertThat(service.studentsFor("mentor1")).extracting(s -> s.getId()).containsExactlyInAnyOrder(ANA, BOJAN);
        assertThat(service.studentsFor("mentor2")).extracting(s -> s.getId()).containsExactly(VERA);
    }

    @Test
    void a_mentor_cannot_report_on_another_mentors_student() {
        assertThatThrownBy(() -> service.saveDraft("mentor2", ANA, YEAR, "x"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(service.reportsFor("mentor2")).isEmpty();
    }

    /** V54 {@code mentor_report_guard_tg}: the author is the student's mentor, checked below the service too. */
    @Test
    void the_database_refuses_a_report_by_someone_other_than_the_students_mentor() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO mentor_report (doctoral_student_id, mentor_id, academic_year) VALUES (?, 2, ?)", ANA, YEAR))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("менторот на студентот");
    }

    // ---- What it is: written, then submitted, then final -----------------------

    @Test
    void the_mentor_drafts_then_submits_it_to_the_council() {
        MentorReport draft = written(ANA);
        assertThat(draft.isDraft()).isTrue();
        // Saving again revises the same draft — one at a time per student.
        MentorReport again = service.saveDraft("mentor1", ANA, YEAR, "Ревидирано.");
        assertThat(again.getId()).isEqualTo(draft.getId());

        service.submit("mentor1", draft.getId());

        MentorReport filed = service.forCouncil(draft.getId());
        assertThat(filed.isDraft()).isFalse();
        assertThat(filed.getEvaluation()).isEqualTo("Ревидирано.");
        assertThat(filed.getSubmittedBy()).isEqualTo("mentor1");
        assertThat(filed.getSubmittedAt()).isNotNull();
    }

    /** V54 {@code mentor_report_evaluation_ck}: „писмен извештај“. */
    @Test
    void an_empty_report_is_not_submitted() {
        MentorReport draft = service.saveDraft("mentor1", ANA, YEAR, "   ");
        assertThatThrownBy(() -> service.submit("mentor1", draft.getId()))
                .hasMessage("mentorReport.error.empty");
        assertThatThrownBy(() -> jdbc.update("""
                UPDATE mentor_report SET status = 'SUBMITTED', submitted_at = now(), submitted_by = 'x'
                 WHERE id = ?""", draft.getId()))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("mentor_report_evaluation_ck");
    }

    /** V54 {@code mentor_report_submitted_shape_ck}: submitted exactly when it says by whom and when. */
    @Test
    void a_submitted_report_says_who_submitted_it_and_when() {
        MentorReport draft = written(ANA);
        assertThatThrownBy(() -> jdbc.update("UPDATE mentor_report SET status = 'SUBMITTED' WHERE id = ?", draft.getId()))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("mentor_report_submitted_shape_ck");
    }

    /** V54 {@code mentor_report_guard_tg}: once with the совет, the report is the совет's record. */
    @Test
    void a_submitted_report_cannot_be_changed_or_deleted() {
        MentorReport draft = written(ANA);
        service.submit("mentor1", draft.getId());

        assertThatThrownBy(() -> service.submit("mentor1", draft.getId()))
                .hasMessage("mentorReport.error.submitted");
        assertThatThrownBy(() -> jdbc.update("UPDATE mentor_report SET evaluation = 'друго' WHERE id = ?", draft.getId()))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("не може да се менува");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM mentor_report WHERE id = ?", draft.getId()))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("не може да се менува");
    }

    /** „најмалку еднаш во годината“ is a floor: a second report in the same year is a new one. */
    @Test
    void more_than_one_report_a_year_is_allowed() {
        service.submit("mentor1", written(ANA).getId());
        MentorReport second = service.saveDraft("mentor1", ANA, YEAR, "Втор извештај.");
        service.submit("mentor1", second.getId());

        assertThat(service.reportsFor("mentor1")).hasSize(2).noneMatch(MentorReport::isDraft);
    }

    /** V54 {@code mentor_report_status_ck}: a draft or submitted — no approval state exists to be in. */
    @Test
    void there_is_no_approved_or_returned_state() {
        MentorReport draft = written(ANA);
        assertThatThrownBy(() -> jdbc.update("""
                UPDATE mentor_report SET status = 'APPROVED', submitted_at = now(), submitted_by = 'x'
                 WHERE id = ?""", draft.getId()))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("mentor_report_status_ck");
    }

    /** V54 {@code mentor_report_one_draft_uq}: one draft at a time per student. */
    @Test
    void the_database_holds_one_draft_per_student() {
        written(ANA);
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO mentor_report (doctoral_student_id, mentor_id, academic_year) VALUES (?, 1, ?)", ANA, YEAR))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("mentor_report_one_draft_uq");
    }

    /** V54 {@code mentor_report_year_ck}. */
    @Test
    void the_academic_year_is_two_consecutive_years() {
        assertThatThrownBy(() -> service.saveDraft("mentor1", ANA, "2025/2027", "x"))
                .hasMessage("mentorReport.error.year");
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO mentor_report (doctoral_student_id, mentor_id, academic_year) VALUES (?, 1, '2025-26')", BOJAN))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("mentor_report_year_ck");
    }

    // ---- Who receives it: the совет ------------------------------------------

    @Test
    void a_draft_is_not_the_councils_to_read() {
        MentorReport draft = written(ANA);
        assertThatThrownBy(() -> service.forCouncil(draft.getId())).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void the_council_sees_every_student_of_the_year_and_which_have_no_report() {
        service.submit("mentor1", written(ANA).getId());
        written(BOJAN);  // a draft does not count

        var rows = service.forCouncil(YEAR);

        // Vera enrolled in November 2026, after 2025/2026 ended: she is not owed a report for it.
        assertThat(rows).extracting(r -> r.student().getId()).containsExactlyInAnyOrder(ANA, BOJAN);
        assertThat(rows).filteredOn(r -> r.student().getId() == ANA).singleElement()
                .satisfies(r -> assertThat(r.missing()).isFalse());
        assertThat(rows).filteredOn(r -> r.student().getId() == BOJAN).singleElement()
                .satisfies(r -> assertThat(r.missing()).isTrue());

        assertThat(service.forCouncil("2026/2027")).extracting(r -> r.student().getId())
                .containsExactlyInAnyOrder(ANA, BOJAN, VERA);
        assertThat(service.forCouncil("2026/2027")).allMatch(MentorReportService.StudentReports::missing);
    }

    @Test
    void the_academic_year_starts_on_the_first_of_october() {
        assertThat(MentorReportService.academicYearOf(LocalDate.of(2026, 9, 30))).isEqualTo("2025/2026");
        assertThat(MentorReportService.academicYearOf(LocalDate.of(2026, 10, 1))).isEqualTo("2026/2027");
    }

    // ---- Kept, never cascaded ---------------------------------------------------

    /** V54 {@code mentor_report_student_fk} (ON DELETE RESTRICT), and undoEnrollment's own refusal. */
    @Test
    void a_student_reported_on_to_the_council_is_not_unenrolled() {
        written(ANA);
        assertThatThrownBy(() -> admin.undoEnrollment(1L, "admin", "грешка"))
                .hasMessage("admin.undo.error.hasReports");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM doctoral_student WHERE id = ?", ANA))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("mentor_report_student_fk");
    }

    /**
     * V54 {@code mentor_report_mentor_fk} (ON DELETE RESTRICT). Mentor 3 is referenced by
     * nothing but the report, placed past the trigger, so the FK is the only thing refusing.
     */
    @Test
    void a_mentor_who_has_reported_is_not_deleted() {
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.execute("""
                INSERT INTO professor (id, first_name, last_name, email) VALUES (3,'T','Treta','m3@example.mk');
                INSERT INTO mentor (id, professor_id) VALUES (3,3);
                INSERT INTO mentor_report (doctoral_student_id, mentor_id, academic_year) VALUES (2, 3, '2025/2026');
                """);
        });
        assertThatThrownBy(() -> jdbc.update("DELETE FROM mentor WHERE id = 3"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("mentor_report_mentor_fk");
    }
}
