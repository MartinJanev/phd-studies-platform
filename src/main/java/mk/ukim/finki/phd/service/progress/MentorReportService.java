package mk.ukim.finki.phd.service.progress;

import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.progress.MentorReport;

import java.time.LocalDate;
import java.util.List;

/**
 * The mentor's written yearly report to the совет на студиската програма (Art. 47(1), TX.21):
 * the mentor writes it about each of their students, at least once a year, and submits it to
 * the совет, which reads it. Nobody approves or returns it — the article gives no such step.
 *
 * <p>Separate from {@link AnnualReportService} (V26), the student's own progress report, whose
 * actors are the open half of question #14.
 */
public interface MentorReportService {

    /** The students admitted under this mentor. Empty for an account that is not a mentor. */
    List<DoctoralStudent> studentsFor(String mentorUsername);

    /** This mentor's reports, drafts and submitted, newest year first. */
    List<MentorReport> reportsFor(String mentorUsername);

    /**
     * Save the mentor's draft for one student — the open draft if there is one, a new one
     * otherwise (one draft at a time per student, V54).
     *
     * @throws org.springframework.security.access.AccessDeniedException when the student is not this mentor's
     * @throws IllegalArgumentException {@code mentorReport.error.year} for a malformed academic year
     */
    MentorReport saveDraft(String mentorUsername, Long studentId, String academicYear, String evaluation);

    /**
     * Submit the draft to the совет. Final: V54 refuses any later change.
     *
     * @throws IllegalStateException {@code mentorReport.error.empty} without a written evaluation,
     *                               {@code mentorReport.error.submitted} when it already was
     */
    void submit(String mentorUsername, Long reportId);

    /** One submitted report, for the совет. */
    MentorReport forCouncil(Long reportId);

    /**
     * Every doctoral student with the reports their mentor submitted for {@code academicYear}.
     * A student with none is the one Art. 47(1)'s „најмалку еднаш во годината“ is still owed for.
     */
    List<StudentReports> forCouncil(String academicYear);

    record StudentReports(DoctoralStudent student, List<MentorReport> reports) {
        public boolean missing() {
            return reports.isEmpty();
        }
    }

    /** The academic year {@code date} falls in, taken to start on 1 October — the convention DevDataSeeder uses. */
    static String academicYearOf(LocalDate date) {
        int start = date.getMonthValue() >= 10 ? date.getYear() : date.getYear() - 1;
        return start + "/" + (start + 1);
    }
}
