package mk.ukim.finki.phd.web.progress;

import mk.ukim.finki.phd.model.progress.DoctoralAnnualReport;
import mk.ukim.finki.phd.service.progress.AnnualReportService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.progress.StudentStatusService;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

@Controller
public class AnnualReportController {

    private final AnnualReportService annualReports;
    private final CurrentUser currentUser;
    private final StudentStatusService studentStatuses;

    public AnnualReportController(AnnualReportService annualReports, CurrentUser currentUser,
                                  StudentStatusService studentStatuses) {
        this.studentStatuses = studentStatuses;
        this.annualReports = annualReports;
        this.currentUser = currentUser;
    }

    @GetMapping("/my/progress")
    public String studentReports(Model model) {
        String username = currentUser.requireUsername();
        model.addAttribute("students", annualReports.studentsForCandidate(username));
        model.addAttribute("studentStatus", studentStatuses.forCandidate(username));
        model.addAttribute("reports", annualReports.reportsForCandidate(username));
        model.addAttribute("reportForm", new AnnualReportForm());
        return "annual/student";
    }

    @PostMapping("/my/progress")
    public String createStudentReport(@ModelAttribute("reportForm") AnnualReportForm form,
                                     RedirectAttributes redirect) {
        try {
            DoctoralAnnualReport report = annualReports.saveDraft(null, form, currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "annual.saved");
            return "redirect:/my/progress/" + report.getId();
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKey(e, "annual.error.save"));
            return "redirect:/my/progress";
        }
    }

    @GetMapping("/my/progress/{reportId}")
    public String studentReport(@PathVariable Long reportId, Model model) {
        String username = currentUser.requireUsername();
        DoctoralAnnualReport report = annualReports.reportForCandidate(reportId, username);
        model.addAttribute("mode", "student");
        model.addAttribute("report", report);
        model.addAttribute("conferences", annualReports.conferencesForCandidate(reportId, username));
        model.addAttribute("reportForm", formFrom(report));
        model.addAttribute("conferenceForm", new ConferenceForm());
        model.addAttribute("editable", editable(report));
        return "annual/detail";
    }

    @PostMapping("/my/progress/{reportId}")
    public String updateStudentReport(@PathVariable Long reportId,
                                     @ModelAttribute("reportForm") AnnualReportForm form,
                                     RedirectAttributes redirect) {
        try {
            annualReports.saveDraft(reportId, form, currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "annual.saved");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKey(e, "annual.error.save"));
        }
        return "redirect:/my/progress/" + reportId;
    }

    @PostMapping("/my/progress/{reportId}/submit")
    public String submitStudentReport(@PathVariable Long reportId,
                                     @ModelAttribute("reportForm") AnnualReportForm form,
                                     RedirectAttributes redirect) {
        try {
            // The submit button posts the edit form: save what is on it, then submit that.
            annualReports.saveDraft(reportId, form, currentUser.requireUsername());
            annualReports.submit(reportId, currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "annual.submitted");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKey(e, "annual.error.submit"));
        }
        return "redirect:/my/progress/" + reportId;
    }

    @PostMapping("/my/progress/{reportId}/conferences")
    public String addConference(@PathVariable Long reportId,
                                @ModelAttribute("conferenceForm") ConferenceForm form,
                                RedirectAttributes redirect) {
        try {
            annualReports.addConference(reportId, form, currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "annual.conferenceAdded");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKey(e, "annual.error.conferenceSave"));
        }
        return "redirect:/my/progress/" + reportId;
    }

    @PostMapping("/my/progress/{reportId}/conferences/{conferenceId}/delete")
    public String removeConference(@PathVariable Long reportId, @PathVariable Long conferenceId,
                                   RedirectAttributes redirect) {
        try {
            annualReports.removeConference(reportId, conferenceId, currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "annual.conferenceRemoved");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKey(e, "annual.error.conferenceSave"));
        }
        return "redirect:/my/progress/" + reportId;
    }

    @GetMapping("/mentor/progress")
    public String mentorReports(Model model) {
        // Same as MentorController.candidates: an account that may act as any role holds the
        // MENTOR authority without a mentor record, so say so instead of letting the service throw.
        boolean notAMentor = !currentUser.isMentor();
        model.addAttribute("notAMentor", notAMentor);
        model.addAttribute("reports", notAMentor ? List.of()
                : annualReports.reportsForMentor(currentUser.requireUsername()));
        return "annual/mentor";
    }

    @GetMapping("/mentor/progress/{reportId}")
    public String mentorReport(@PathVariable Long reportId, Model model) {
        String username = currentUser.requireUsername();
        DoctoralAnnualReport report = annualReports.reportForMentor(reportId, username);
        model.addAttribute("mode", "mentor");
        model.addAttribute("report", report);
        model.addAttribute("conferences", annualReports.conferencesForMentor(reportId, username));
        model.addAttribute("editable", false);
        return "annual/detail";
    }

    @PostMapping("/mentor/progress/{reportId}/review")
    public String mentorReview(@PathVariable Long reportId, @RequestParam String decision,
                               @RequestParam(required = false) String feedback,
                               RedirectAttributes redirect) {
        try {
            annualReports.reviewByMentor(reportId, currentUser.role().orElseThrow(), currentUser.requireUsername(),
                    approval(decision), feedback);
            redirect.addFlashAttribute("noticeKey", "annual.mentorReviewed");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKey(e, "annual.error.review"));
        }
        return "redirect:/mentor/progress/" + reportId;
    }

    @GetMapping("/reports")
    public String programmeReports(@RequestParam(required = false) String year, Model model) {
        ActorRole role = currentUser.role().orElseThrow();
        List<DoctoralAnnualReport> all = annualReports.reportsForProgramme(null, role, currentUser.requireUsername());
        List<DoctoralAnnualReport> filtered = year == null || year.isBlank() ? all : all.stream()
                .filter(r -> year.equals(r.getAcademicYear())).toList();
        Set<String> years = new TreeSet<>((a, b) -> b.compareTo(a));
        all.forEach(r -> years.add(r.getAcademicYear()));
        model.addAttribute("reports", filtered);
        model.addAttribute("years", years);
        model.addAttribute("selectedYear", year == null ? "" : year);
        return "annual/coordinator";
    }

    @GetMapping("/reports/{reportId}")
    public String programmeReport(@PathVariable Long reportId, Model model) {
        ActorRole role = currentUser.role().orElseThrow();
        String username = currentUser.requireUsername();
        // Refused (403) for a координатор bound to other programmes — V36.
        DoctoralAnnualReport report = annualReports.reportForProgramme(reportId, role, username);
        model.addAttribute("mode", "programme");
        model.addAttribute("report", report);
        model.addAttribute("conferences", annualReports.conferencesForProgramme(reportId, role, username));
        model.addAttribute("canDecide", annualReports.mayDecide(reportId, role, username));
        model.addAttribute("editable", false);
        return "annual/detail";
    }

    @PostMapping("/reports/{reportId}/review")
    public String programmeDecision(@PathVariable Long reportId, @RequestParam String decision,
                                    @RequestParam(required = false) String feedback,
                                    RedirectAttributes redirect) {
        try {
            annualReports.decide(reportId, currentUser.role().orElseThrow(), currentUser.requireUsername(),
                    approval(decision), feedback);
            redirect.addFlashAttribute("noticeKey", "annual.coordinatorReviewed");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKey(e, "annual.error.review"));
        }
        return "redirect:/reports/" + reportId;
    }

    private static AnnualReportForm formFrom(DoctoralAnnualReport report) {
        AnnualReportForm form = new AnnualReportForm();
        form.setStudentId(report.getStudent().getId());
        form.setAcademicYear(report.getAcademicYear());
        form.setResearchProgress(report.getResearchProgress());
        form.setCompletedWork(report.getCompletedWork());
        form.setChallenges(report.getChallenges());
        form.setNextYearPlan(report.getNextYearPlan());
        return form;
    }

    private static boolean editable(DoctoralAnnualReport report) {
        return Set.of("DRAFT", "SUPERVISOR_REVISION", "COORDINATOR_REVISION").contains(report.getStatus());
    }

    private static String errorKey(RuntimeException e, String fallback) {
        String message = e.getMessage();
        return message != null && message.startsWith("annual.error.") ? message : fallback;
    }

    private static boolean approval(String decision) {
        if ("approve".equals(decision)) return true;
        if ("return".equals(decision)) return false;
        throw new IllegalArgumentException("annual.error.decision");
    }
}
