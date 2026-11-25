package mk.ukim.finki.phd.web.common.admin;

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

    public AdminController(AdminService admin, CurrentUser currentUser) {
        this.admin = admin;
        this.currentUser = currentUser;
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
        redirect.addFlashAttribute("notice", "Зачувано.");
        return "redirect:/admin/applications";
    }

    @PostMapping("/applications/{id}/status")
    public String forceStatus(@PathVariable Long id, @RequestParam ApplicationStatus status,
                              @RequestParam(required = false) String note,
                              RedirectAttributes redirect) {
        try {
            admin.forceStatus(id, status, currentUser.requireUsername(), note);
            redirect.addFlashAttribute("notice", "Статусот е сменет на " + status + ".");
        } catch (RuntimeException e) {
            // Other guards (mentor capacity, documents, deadlines) still apply to admin.
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/applications";
    }

    @PostMapping("/applications/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            admin.deleteApplication(id);
            redirect.addFlashAttribute("notice", "Пријавата е избришана.");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/applications";
    }
}
