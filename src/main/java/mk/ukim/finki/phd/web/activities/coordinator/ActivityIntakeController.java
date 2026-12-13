package mk.ukim.finki.phd.web.activities.coordinator;

import mk.ukim.finki.phd.service.activities.ActivitySubmissionService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * A42.2e, diagram A.1: the organiser receives the пријави of an event, checks the documents,
 * returns one with a reason or accepts it, orders the accepted conference talks, and prints О12.
 */
@Controller
@RequestMapping("/activities")
public class ActivityIntakeController {

    private final ActivitySubmissionService service;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public ActivityIntakeController(ActivitySubmissionService service, CurrentUser currentUser, ErrorKeys errorKeys) {
        this.service = service;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    @GetMapping("/events/{eventId}/intake")
    public String intake(@PathVariable Long eventId, Model model) {
        model.addAttribute("intake", service.intake(eventId, currentUser.role().orElseThrow(), currentUser.requireUsername()));
        return "activities/intake";
    }

    /** A42.2f: О12, printed from the browser and sent to the школа за докторски студии outside the system. */
    @GetMapping("/events/{eventId}/o12")
    public String o12(@PathVariable Long eventId, Model model) {
        model.addAttribute("list", service.o12(eventId, currentUser.role().orElseThrow(), currentUser.requireUsername()));
        return "activities/o12";
    }

    @PostMapping("/events/{eventId}/submissions/{id}/return")
    public String returnToStudent(@PathVariable Long eventId, @PathVariable Long id, @RequestParam String reason,
                                  RedirectAttributes redirect) {
        return act(eventId, redirect, "activities.notice.returned", "activities.error.return",
                () -> service.returnToStudent(id, reason, currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @PostMapping("/events/{eventId}/submissions/{id}/accept")
    public String accept(@PathVariable Long eventId, @PathVariable Long id, RedirectAttributes redirect) {
        return act(eventId, redirect, "activities.notice.accepted", "activities.error.accept",
                () -> service.accept(id, currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @PostMapping("/events/{eventId}/submissions/{id}/move")
    public String move(@PathVariable Long eventId, @PathVariable Long id, @RequestParam boolean up,
                       RedirectAttributes redirect) {
        return act(eventId, redirect, "activities.notice.moved", "activities.error.move",
                () -> service.moveOnAgenda(id, up, currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @GetMapping("/documents/{docId}")
    public ResponseEntity<InputStreamResource> download(@PathVariable Long docId) {
        var doc = service.download(docId, currentUser.role().orElseThrow(), currentUser.requireUsername());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + doc.fileName() + "\"")
                .contentType(MediaType.parseMediaType(doc.contentType()))
                .body(new InputStreamResource(doc.content()));
    }

    private String act(Long eventId, RedirectAttributes redirect, String noticeKey, String fallback, Runnable action) {
        try {
            action.run();
            redirect.addFlashAttribute("noticeKey", noticeKey);
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, fallback));
        }
        return "redirect:/activities/events/" + eventId + "/intake";
    }
}
