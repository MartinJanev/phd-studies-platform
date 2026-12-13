package mk.ukim.finki.phd.web.enrollment.mentor;

import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.enrollment.SubjectChangeRequestService;
import mk.ukim.finki.phd.service.enrollment.SubjectEnrolmentService;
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

/** RC.13b: the mentor files a молба for changing an enrolled student's subjects (Art. 37(3)). */
@Controller
@RequestMapping("/mentor/candidates/{id}/subject-changes")
public class SubjectChangeMentorController {

    private final SubjectChangeRequestService service;
    private final SubjectEnrolmentService subjects;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public SubjectChangeMentorController(SubjectChangeRequestService service, SubjectEnrolmentService subjects,
                                         CurrentUser currentUser, ErrorKeys errorKeys) {
        this.service = service;
        this.subjects = subjects;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    @GetMapping
    public String form(@PathVariable Long id, Model model) {
        model.addAttribute("form", service.form(id, currentUser.requireUsername()));
        model.addAttribute("postUrl", "/mentor/candidates/" + id + "/subject-changes");
        model.addAttribute("backUrl", "/mentor/candidates/" + id + "/subjects");
        model.addAttribute("canApply", true);
        return "enrollment/subject-changes";
    }

    @PostMapping
    public String file(@PathVariable Long id, @RequestParam String rationale,
                       @RequestParam(required = false) String feeReference,
                       @RequestParam(name = "drop", required = false) List<Long> drop,
                       @RequestParam(name = "add", required = false) List<Long> add,
                       RedirectAttributes redirect) {
        try {
            service.file(id, rationale, feeReference, drop, add, currentUser.role().orElseThrow(), currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "subjectChange.notice.filed");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "subjectChange.error.file"));
        }
        return "redirect:/mentor/candidates/" + id + "/subject-changes";
    }

    @PostMapping("/{requestId}/apply")
    public String apply(@PathVariable Long id, @PathVariable Long requestId,
                        @RequestParam(name = "semester", required = false) List<Short> semesters,
                        RedirectAttributes redirect) {
        try {
            subjects.applyApprovedChange(id, requestId, semesters, currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "subjectChange.notice.applied");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "subjectChange.error.apply"));
        }
        return "redirect:/mentor/candidates/" + id + "/subject-changes";
    }
}
