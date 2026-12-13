package mk.ukim.finki.phd.web.enrollment.council;

import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.enrollment.SubjectChangeRequestService;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** RC.13b, Art. 37(4): the совет на студиската програма decides each молба for changing subjects. */
@Controller
@RequestMapping("/council/subject-changes")
public class SubjectChangeCouncilController {

    private final SubjectChangeRequestService service;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public SubjectChangeCouncilController(SubjectChangeRequestService service, CurrentUser currentUser, ErrorKeys errorKeys) {
        this.service = service;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    @GetMapping
    public String inbox(Model model) {
        model.addAttribute("awaiting", service.awaitingDecision());
        model.addAttribute("decided", service.decided());
        return "council/subject-changes";
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model) {
        model.addAttribute("request", service.forDecision(id));
        return "council/subject-change";
    }

    @PostMapping("/{id}/decide")
    public String decide(@PathVariable Long id, @RequestParam boolean approve, @RequestParam String rationale,
                         RedirectAttributes redirect) {
        try {
            service.decide(id, approve, rationale, currentUser.role().orElseThrow(), currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", approve ? "subjectChange.notice.approved" : "subjectChange.notice.rejected");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "subjectChange.error.decide"));
        }
        return "redirect:/council/subject-changes/" + id;
    }
}
