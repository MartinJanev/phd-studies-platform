package mk.ukim.finki.phd.web.progress;

import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.progress.MentorReport;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.progress.MentorReportService;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.List;

/**
 * The mentor's yearly report to the совет (Art. 47(1), TX.21): written by the mentor at
 * {@code /mentor/yearly-reports}, read by the совет at {@code /council/mentor-reports}, which
 * SecurityConfig gives to {@code SP_COUNCIL} alone — the article addresses the report to the
 * совет, not the координатор.
 */
@Controller
public class MentorReportController {

    private final MentorReportService reports;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public MentorReportController(MentorReportService reports, CurrentUser currentUser, ErrorKeys errorKeys) {
        this.reports = reports;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    /** One student of this mentor: the reports filed about them, and the draft being written. */
    public record StudentRow(DoctoralStudent student, List<MentorReport> submitted, MentorReport draft) {}

    @GetMapping("/mentor/yearly-reports")
    public String mentorReports(Model model) {
        String me = currentUser.requireUsername();
        boolean notAMentor = !currentUser.isMentor();
        model.addAttribute("notAMentor", notAMentor);
        List<MentorReport> mine = notAMentor ? List.of() : reports.reportsFor(me);
        List<StudentRow> rows = (notAMentor ? List.<DoctoralStudent>of() : reports.studentsFor(me)).stream()
                .map(s -> new StudentRow(s,
                        mine.stream().filter(r -> !r.isDraft() && r.getStudent().getId().equals(s.getId())).toList(),
                        mine.stream().filter(r -> r.isDraft() && r.getStudent().getId().equals(s.getId()))
                                .findFirst().orElse(null)))
                .toList();
        model.addAttribute("rows", rows);
        model.addAttribute("currentYear", MentorReportService.academicYearOf(LocalDate.now()));
        return "mentor/yearly-reports";
    }

    @PostMapping("/mentor/yearly-reports")
    public String saveDraft(@RequestParam Long studentId, @RequestParam String academicYear,
                            @RequestParam(required = false) String evaluation,
                            @RequestParam(defaultValue = "false") boolean submit,
                            RedirectAttributes redirect) {
        String me = currentUser.requireUsername();
        try {
            MentorReport saved = reports.saveDraft(me, studentId, academicYear, evaluation);
            if (submit) {
                reports.submit(me, saved.getId());
                redirect.addFlashAttribute("noticeKey", "mentorReport.notice.submitted");
            } else {
                redirect.addFlashAttribute("noticeKey", "mentorReport.notice.saved");
            }
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "mentorReport.error.save"));
        }
        return "redirect:/mentor/yearly-reports#student-" + studentId;
    }

    @GetMapping("/council/mentor-reports")
    public String councilReports(@RequestParam(required = false) String year, Model model) {
        String academicYear = year == null || year.isBlank()
                ? MentorReportService.academicYearOf(LocalDate.now()) : year.strip();
        model.addAttribute("year", academicYear);
        try {
            model.addAttribute("rows", reports.forCouncil(academicYear));
        } catch (IllegalArgumentException e) {
            model.addAttribute("rows", List.of());
            model.addAttribute("errorKey", errorKeys.of(e, "mentorReport.error.year"));
        }
        return "council/mentor-reports";
    }

    @GetMapping("/council/mentor-reports/{id}")
    public String councilReport(@PathVariable Long id, Model model) {
        model.addAttribute("report", reports.forCouncil(id));
        return "council/mentor-report";
    }
}
