package mk.ukim.finki.phd.web.enrollment.council;

import mk.ukim.finki.phd.model.enrollment.CrossProgrammeReview.Outcome;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.enrollment.CrossProgrammeReviewService;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/** T6.8, elaborate p.18 rule 4: the совет reviews selections with subjects from another programme. */
@Controller
@RequestMapping("/council/cross-programme")
public class CrossProgrammeReviewController {

    private final CrossProgrammeReviewService service;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public CrossProgrammeReviewController(CrossProgrammeReviewService service, CurrentUser currentUser,
                                          ErrorKeys errorKeys) {
        this.service = service;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    @GetMapping
    public String inbox(Model model) {
        ActorRole role = currentUser.role().orElseThrow();
        String username = currentUser.requireUsername();
        model.addAttribute("awaiting", service.awaiting(role, username));
        model.addAttribute("reviewed", service.reviewed(role, username));
        return "council/cross-programme-reviews";
    }

    @GetMapping("/{applicationId}")
    public String detail(@PathVariable Long applicationId, Model model) {
        model.addAttribute("detail", service.detail(applicationId, currentUser.role().orElseThrow(),
                currentUser.requireUsername()));
        return "council/cross-programme-review";
    }

    @PostMapping("/{applicationId}")
    public String record(@PathVariable Long applicationId, @RequestParam Outcome outcome,
                         @RequestParam(required = false) String note,
                         @RequestParam(required = false) List<Long> courseId, RedirectAttributes redirect) {
        try {
            service.record(applicationId, outcome, note, courseId, currentUser.role().orElseThrow(),
                    currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "crossReview.notice.recorded");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "crossReview.error.record"));
            redirect.addFlashAttribute("note", note);   // what was typed is not lost
        }
        return "redirect:/council/cross-programme/" + applicationId;
    }
}
