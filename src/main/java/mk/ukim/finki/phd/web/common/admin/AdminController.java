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
