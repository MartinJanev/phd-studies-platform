package mk.ukim.finki.phd.web.activities.commission;

import mk.ukim.finki.phd.model.enumerations.CommissionStatus;
import mk.ukim.finki.phd.service.activities.CommissionService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * A42.3e. The mentor or the Совет proposes a seminar commission and the Совет approves it
 * (Art. 42(2), diagram A.3); for a conference the coordinator assembles it once the school has
 * named its representative (Art. 42(4), diagram A.1). What each actor sees and may do is the
 * service's, which reads it from the transition rows.
 */
@Controller
@RequestMapping("/commissions")
public class CommissionController {

    private final CommissionService service;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public CommissionController(CommissionService service, CurrentUser currentUser, ErrorKeys errorKeys) {
        this.service = service;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("rows", service.overview(currentUser.role().orElseThrow(), currentUser.requireUsername()));
        return "commissions/list";
    }

    @GetMapping("/submissions/{id}")
    public String view(@PathVariable Long id, Model model) {
        model.addAttribute("view", service.view(id, currentUser.role().orElseThrow(), currentUser.requireUsername()));
        return "commissions/view";
    }

    @PostMapping("/submissions/{id}/create")
    public String create(@PathVariable Long id, RedirectAttributes redirect) {
        return act(id, redirect, "commission.notice.created", "commission.error.create",
                () -> service.create(id, currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @PostMapping("/submissions/{id}/members")
    public String addMember(@PathVariable Long id, @RequestParam Long userId, RedirectAttributes redirect) {
        return act(id, redirect, "commission.notice.memberAdded", "commission.error.addMember",
                () -> service.addMember(id, userId, currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @PostMapping("/submissions/{id}/members/{userId}/remove")
    public String removeMember(@PathVariable Long id, @PathVariable Long userId, RedirectAttributes redirect) {
        return act(id, redirect, "commission.notice.memberRemoved", "commission.error.removeMember",
                () -> service.removeMember(id, userId, currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @PostMapping("/submissions/{id}/step")
    public String step(@PathVariable Long id, @RequestParam CommissionStatus to,
                       @RequestParam(required = false) String note, RedirectAttributes redirect) {
        return act(id, redirect, "commission.notice.stepped." + to, "commission.error.step",
                () -> service.step(id, to, note, currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    private String act(Long id, RedirectAttributes redirect, String noticeKey, String fallback, Runnable action) {
        try {
            action.run();
            redirect.addFlashAttribute("noticeKey", noticeKey);
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, fallback));
        }
        return "redirect:/commissions/submissions/" + id;
    }
}
