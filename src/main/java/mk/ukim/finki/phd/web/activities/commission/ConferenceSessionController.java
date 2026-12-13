package mk.ukim.finki.phd.web.activities.commission;

import mk.ukim.finki.phd.model.enumerations.ActivitySubmissionStatus;
import mk.ukim.finki.phd.service.activities.ConferenceSessionService;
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
 * A42.5b and A42.5c. The conference session of diagram A.2 — per candidate, in agenda order, the
 * commission records ОСВОЕНИ / НЕОСВОЕНИ ЕКТС and its three members sign; then the organiser marks
 * the event HELD — and each candidate's printable записник. Who may do what is the service's,
 * which asks the database (V78) the same question its guards ask.
 */
@Controller
@RequestMapping("/commissions")
public class ConferenceSessionController {

    private final ConferenceSessionService service;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public ConferenceSessionController(ConferenceSessionService service, CurrentUser currentUser, ErrorKeys errorKeys) {
        this.service = service;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    @GetMapping("/sessions")
    public String list(Model model) {
        model.addAttribute("rows", service.sessions(currentUser.role().orElseThrow(), currentUser.requireUsername()));
        return "commissions/sessions";
    }

    @GetMapping("/sessions/{eventId}")
    public String session(@PathVariable Long eventId, Model model) {
        model.addAttribute("meeting", service.session(eventId, currentUser.role().orElseThrow(), currentUser.requireUsername()));
        return "commissions/session";
    }

    @PostMapping("/sessions/{eventId}/submissions/{submissionId}/outcome")
    public String record(@PathVariable Long eventId, @PathVariable Long submissionId,
                         @RequestParam ActivitySubmissionStatus outcome, @RequestParam(required = false) String note,
                         @RequestParam(required = false) Integer version, RedirectAttributes redirect) {
        // version: the record the member read, absent when none was recorded yet (V78, H1).
        return act(eventId, redirect, "session.notice.recorded", "session.error.record",
                () -> service.record(eventId, submissionId, outcome, note, version,
                        currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @PostMapping("/sessions/{eventId}/submissions/{submissionId}/sign")
    public String sign(@PathVariable Long eventId, @PathVariable Long submissionId, @RequestParam int version,
                       RedirectAttributes redirect) {
        return act(eventId, redirect, "session.notice.signed", "session.error.sign",
                () -> service.sign(eventId, submissionId, version, currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @PostMapping("/sessions/{eventId}/held")
    public String held(@PathVariable Long eventId, RedirectAttributes redirect) {
        return act(eventId, redirect, "session.notice.held", "session.error.held",
                () -> service.markHeld(eventId, currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @GetMapping("/minutes/{submissionId}")
    public String minutes(@PathVariable Long submissionId, Model model) {
        model.addAttribute("minutes", service.minutes(submissionId, currentUser.role().orElseThrow(), currentUser.requireUsername()));
        return "commissions/minutes";
    }

    private String act(Long eventId, RedirectAttributes redirect, String noticeKey, String fallback, Runnable action) {
        try {
            action.run();
            redirect.addFlashAttribute("noticeKey", noticeKey);
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, fallback));
        }
        return "redirect:/commissions/sessions/" + eventId;
    }
}
