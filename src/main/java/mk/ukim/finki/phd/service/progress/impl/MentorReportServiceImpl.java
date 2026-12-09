package mk.ukim.finki.phd.service.progress.impl;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Mentor;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.progress.MentorReport;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.enrollment.DoctoralStudentRepository;
import mk.ukim.finki.phd.repository.progress.MentorReportRepository;
import mk.ukim.finki.phd.service.progress.MentorReportService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class MentorReportServiceImpl implements MentorReportService {

    private final MentorReportRepository reports;
    private final DoctoralStudentRepository students;
    private final AppUserRepository users;

    public MentorReportServiceImpl(MentorReportRepository reports, DoctoralStudentRepository students,
                                   AppUserRepository users) {
        this.reports = reports;
        this.students = students;
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DoctoralStudent> studentsFor(String mentorUsername) {
        Mentor mentor = mentorOf(mentorUsername);
        return mentor == null ? List.of() : students.findForMentor(mentor.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<MentorReport> reportsFor(String mentorUsername) {
        Mentor mentor = mentorOf(mentorUsername);
        return mentor == null ? List.of() : reports.findForMentor(mentor.getId());
    }

    @Override
    @Transactional
    public MentorReport saveDraft(String mentorUsername, Long studentId, String academicYear, String evaluation) {
        Mentor mentor = requireMentor(mentorUsername);
        validateAcademicYear(academicYear);
        DoctoralStudent student = students.findById(studentId)
                .orElseThrow(() -> new IllegalArgumentException("no doctoral student " + studentId));
        // V54 refuses it too; refused here so the screen gets a 403 rather than a constraint.
        if (!mentor.getId().equals(student.getApplication().getProposedMentorId())) {
            throw new AccessDeniedException("this student is not assigned to this mentor");
        }
        MentorReport report = reports.findByStudentIdAndStatus(studentId, MentorReport.DRAFT)
                .orElseGet(() -> new MentorReport(student, mentor, academicYear));
        report.revise(academicYear, evaluation == null ? "" : evaluation.strip());
        return reports.saveAndFlush(report);
    }

    @Override
    @Transactional
    public void submit(String mentorUsername, Long reportId) {
        Mentor mentor = requireMentor(mentorUsername);
        MentorReport report = reports.findById(reportId)
                .orElseThrow(() -> new IllegalArgumentException("no mentor report " + reportId));
        if (!mentor.getId().equals(report.getMentor().getId())) {
            throw new AccessDeniedException("this report is another mentor's");
        }
        if (!report.isDraft()) {
            throw new IllegalStateException("mentorReport.error.submitted");
        }
        // „писмен извештај“ — V54's mentor_report_evaluation_ck says the same.
        if (report.getEvaluation().isBlank()) {
            throw new IllegalStateException("mentorReport.error.empty");
        }
        report.markSubmitted(mentorUsername, Instant.now());
        reports.saveAndFlush(report);
    }

    @Override
    @Transactional(readOnly = true)
    public MentorReport forCouncil(Long reportId) {
        MentorReport report = reports.findForDisplay(reportId)
                .orElseThrow(() -> new IllegalArgumentException("no mentor report " + reportId));
        // A draft is the mentor's working copy; the совет receives what was submitted.
        if (report.isDraft()) {
            throw new AccessDeniedException("a draft is not submitted to the совет");
        }
        return report;
    }

    @Override
    @Transactional(readOnly = true)
    public List<StudentReports> forCouncil(String academicYear) {
        validateAcademicYear(academicYear);
        Map<Long, List<MentorReport>> byStudent = reports.findSubmittedIn(academicYear).stream()
                .collect(Collectors.groupingBy(r -> r.getStudent().getId()));
        // Every student enrolled by the end of that year, so the ones with no report show as
        // owed one. A student enrolled after it was not a student in it.
        Instant yearEnds = java.time.LocalDate.of(Integer.parseInt(academicYear.substring(5)), 10, 1)
                .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant();
        return students.findAllForDisplay().stream()
                .filter(s -> s.getEnrolledAt().isBefore(yearEnds))
                .map(s -> new StudentReports(s, byStudent.getOrDefault(s.getId(), List.of())))
                .toList();
    }

    /** The account's mentor record, or null when it has none (the role-switching demo account). */
    private Mentor mentorOf(String username) {
        return users.findByUsernameIgnoreCase(username).map(AppUser::getMentor).orElse(null);
    }

    private Mentor requireMentor(String username) {
        Mentor mentor = mentorOf(username);
        if (mentor == null) {
            throw new AccessDeniedException("this account is not linked to a mentor");
        }
        return mentor;
    }

    private static void validateAcademicYear(String value) {
        if (value == null || !value.matches("^[0-9]{4}/[0-9]{4}$")
                || Integer.parseInt(value.substring(5)) != Integer.parseInt(value.substring(0, 4)) + 1) {
            throw new IllegalArgumentException("mentorReport.error.year");
        }
    }
}
