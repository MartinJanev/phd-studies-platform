package mk.ukim.finki.phd.web.enrollment.candidate;

import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.enrollment.SubjectChangeRequestService;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/** RC.13b: the enrolled student files their own молба for changing subjects (Art. 37(3)). */
@Controller
@RequestMapping("/my/subject-changes")
public class MySubjectChangeController {

    private final SubjectChangeRequestService service;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public MySubjectChangeController(SubjectChangeRequestService service, CurrentUser currentUser, ErrorKeys errorKeys) {
        this.service = service;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    @GetMapping
    public String form(Model model) {
        String me = currentUser.requireUsername();
        service.enrolledApplicationOf(me).ifPresent(app -> model.addAttribute("form", service.form(app, me)));
        model.addAttribute("postUrl", "/my/subject-changes");
        return "enrollment/subject-changes";
    }

    @PostMapping
    public String file(@RequestParam String rationale, @RequestParam(required = false) String feeReference,
                       @RequestParam(name = "drop", required = false) List<Long> drop,
                       @RequestParam(name = "add", required = false) List<Long> add,
                       RedirectAttributes redirect) {
        String me = currentUser.requireUsername();
        try {
            Long app = service.enrolledApplicationOf(me)
                    .orElseThrow(() -> new IllegalStateException("subjectChange.error.notEnrolled"));
            service.file(app, rationale, feeReference, drop, add, currentUser.role().orElseThrow(), me);
            redirect.addFlashAttribute("noticeKey", "subjectChange.notice.filed");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "subjectChange.error.file"));
        }
        return "redirect:/my/subject-changes";
    }
}
