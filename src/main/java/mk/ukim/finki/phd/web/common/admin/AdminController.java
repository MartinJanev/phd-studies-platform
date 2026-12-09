package mk.ukim.finki.phd.web.common.admin;

import mk.ukim.finki.phd.web.common.ErrorKeys;
import mk.ukim.finki.phd.service.common.AdminService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Administration and demo tooling. Reachable only by an account that may switch roles. */
@Controller
@RequestMapping("/admin")
public class AdminController {

    private final AdminService admin;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public AdminController(AdminService admin, CurrentUser currentUser, ErrorKeys errorKeys) {
        this.admin = admin;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    @GetMapping("/applications")
    public String applications(Model model) {
        model.addAttribute("applications", admin.allApplications());
        model.addAttribute("statuses", ApplicationStatus.values());
        model.addAttribute("matriculation", admin.matriculationNumbers());
        return "admin/applications";
    }

    @PostMapping("/applications/{id}/edit")
    public String edit(@PathVariable Long id, @RequestParam String researchInterest,
                       RedirectAttributes redirect) {
        admin.editApplication(id, researchInterest);
        redirect.addFlashAttribute("noticeKey", "admin.notice.saved");
        return "redirect:/admin/applications";
    }

    @PostMapping("/applications/{id}/status")
    public String forceStatus(@PathVariable Long id, @RequestParam ApplicationStatus status,
                              @RequestParam(required = false) String note,
                              RedirectAttributes redirect) {
        try {
            admin.forceStatus(id, status, currentUser.requireUsername(), note);
            redirect.addFlashAttribute("noticeKey", "admin.notice.statusChanged");
            redirect.addFlashAttribute("noticeStatus", status.name());
        } catch (RuntimeException e) {
            // Other guards (mentor capacity, documents, deadlines) still apply to admin.
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "admin.error.status"));
        }
        return "redirect:/admin/applications";
    }

    /** Undo a mistaken enrollment (TX.8): the досие goes and the status returns, together. */
    @PostMapping("/applications/{id}/undo-enrollment")
    public String undoEnrollment(@PathVariable Long id, @RequestParam String reason,
                                 RedirectAttributes redirect) {
        try {
            admin.undoEnrollment(id, currentUser.requireUsername(), reason);
            redirect.addFlashAttribute("noticeKey", "admin.undo.notice.done");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "admin.undo.error.failed"));
        }
        return "redirect:/admin/applications";
    }

    /** Withdraw the совет's decision (TX.10): the outcome goes and the status returns, together. */
    @PostMapping("/applications/{id}/reopen-review")
    public String reopenAcademicReview(@PathVariable Long id, @RequestParam String reason,
                                       RedirectAttributes redirect) {
        try {
            admin.reopenAcademicReview(id, currentUser.requireUsername(), reason);
            redirect.addFlashAttribute("noticeKey", "admin.reopen.notice.done");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "admin.reopen.error.failed"));
        }
        return "redirect:/admin/applications";
    }

    // ---- конкурси (TX.6) ---------------------------------------------------

    @GetMapping("/calls")
    public String calls(Model model) {
        var calls = admin.allCalls();
        model.addAttribute("calls", calls);
        model.addAttribute("corrections", admin.callCorrections());
        model.addAttribute("statusChanges", admin.callStatusChanges());
        // Call id → the status a step back leads to; absent when none is allowed.
        java.util.Map<Long, String> stepBack = new java.util.HashMap<>();
        for (var c : calls) {
            String to = admin.callStepBackTarget(c.getStatus());
            if (to != null) stepBack.put(c.getId(), to);
        }
        model.addAttribute("stepBack", stepBack);
        return "admin/calls";
    }

    /**
     * Take a конкурс one lifecycle step back (TX.11): ARCHIVED → CLOSED or CLOSED → ACTIVE,
     * reason required, recorded as the logged-in account. Never back to PUBLISHED or DRAFT.
     */
    @PostMapping("/calls/{id}/step-back")
    public String stepCallBack(@PathVariable Long id, @RequestParam(required = false) String reason,
                               RedirectAttributes redirect) {
        try {
            admin.stepCallBack(id, currentUser.requireUsername(), reason);
            redirect.addFlashAttribute("noticeKey", "admin.calls.stepBack.notice");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "admin.calls.stepBack.error"));
        }
        return "redirect:/admin/calls";
    }

    /** Correct a конкурс's text, at any status. Recorded per field, as the logged-in account. */
    @PostMapping("/calls/{id}")
    public String correctCall(@PathVariable Long id,
                              @RequestParam String name,
                              @RequestParam(required = false) String nameEn,
                              @RequestParam String organizerUnit,
                              @RequestParam(required = false) String selectionCriteria,
                              @RequestParam(required = false) String otherElements,
                              @RequestParam(required = false) String organizerUnitEn,
                              @RequestParam(required = false) String selectionCriteriaEn,
                              @RequestParam(required = false) String otherElementsEn,
                              RedirectAttributes redirect) {
        try {
            admin.correctCall(id, new AdminService.CallText(name, nameEn, organizerUnit,
                    selectionCriteria, otherElements, organizerUnitEn, selectionCriteriaEn, otherElementsEn),
                    currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "admin.calls.notice.saved");
        } catch (RuntimeException e) {
            // e.g. V15: a published конкурс cannot be left without критериуми за селекција.
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "admin.calls.error.save"));
        }
        return "redirect:/admin/calls";
    }

    // ---- координатори и студиски програми (TX.9) ---------------------------

    /** Who coordinates which programme. Without an assignment a координатор can act on nothing (V36). */
    @GetMapping("/coordinators")
    public String coordinators(Model model) {
        model.addAttribute("accounts", admin.programmeAssignments());
        model.addAttribute("studyProgrammes", admin.allStudyProgrammes());
        return "admin/coordinators";
    }

    @PostMapping("/coordinators/{userId}/assign")
    public String assignProgramme(@PathVariable Long userId, @RequestParam Long studyProgramId,
                                  RedirectAttributes redirect) {
        try {
            admin.assignProgramme(userId, studyProgramId, currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "admin.coordinators.notice.assigned");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "admin.coordinators.error.assign"));
        }
        return "redirect:/admin/coordinators";
    }

    @PostMapping("/coordinators/{userId}/unassign")
    public String unassignProgramme(@PathVariable Long userId, @RequestParam Long studyProgramId,
                                    RedirectAttributes redirect) {
        try {
            admin.unassignProgramme(userId, studyProgramId);
            redirect.addFlashAttribute("noticeKey", "admin.coordinators.notice.removed");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "admin.coordinators.error.remove"));
        }
        return "redirect:/admin/coordinators";
    }

    @PostMapping("/applications/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            admin.deleteApplication(id);
            redirect.addFlashAttribute("noticeKey", "admin.notice.deleted");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "admin.error.delete"));
        }
        return "redirect:/admin/applications";
    }
}
