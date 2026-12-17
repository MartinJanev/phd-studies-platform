package mk.ukim.finki.phd.web.activities.coordinator;

import mk.ukim.finki.phd.model.enumerations.ActivityEventStatus;
import mk.ukim.finki.phd.service.activities.ActivityEventService;
import mk.ukim.finki.phd.service.activities.ActivityEventService.StepInput;
import mk.ukim.finki.phd.service.activities.ActivityMailService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Art. 42 events for their organiser (A42.1d, diagram A.1): the programme's obligations, and
 * each seminar round or conference stepped from DRAFT to ARCHIVED. The buttons offered are the
 * edges the database grants the acting role; the database checks each step again.
 */
@Controller
@RequestMapping("/activities")
public class ActivityEventController {

    private final ActivityEventService service;
    private final ActivityMailService mail;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public ActivityEventController(ActivityEventService service, ActivityMailService mail, CurrentUser currentUser,
                                   ErrorKeys errorKeys) {
        this.service = service;
        this.mail = mail;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("definitions", service.definitions(currentUser.role().orElseThrow(), currentUser.requireUsername()));
        model.addAttribute("events", service.events(currentUser.role().orElseThrow(), currentUser.requireUsername()));
        return "activities/list";
    }

    @PostMapping("/events")
    public String create(@RequestParam Long definitionId, @RequestParam String academicYear, RedirectAttributes redirect) {
        try {
            Long id = service.create(definitionId, academicYear, currentUser.role().orElseThrow(), currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "activities.notice.created");
            return "redirect:/activities/events/" + id;
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "activities.error.create"));
            return "redirect:/activities";
        }
    }

    @GetMapping("/events/{id}")
    public String detail(@PathVariable Long id, Model model) {
        model.addAttribute("detail", service.detail(id, currentUser.role().orElseThrow(), currentUser.requireUsername()));
        model.addAttribute("representatives", service.schoolRepresentatives());
        model.addAttribute("deliveries", mail.deliveries(id, currentUser.role().orElseThrow(), currentUser.requireUsername()));
        return "activities/event";
    }

    @PostMapping("/events/{id}/edit")
    public String edit(@PathVariable Long id, @RequestParam String academicYear, RedirectAttributes redirect) {
        return act(id, redirect, "activities.notice.saved", "activities.error.edit",
                () -> service.editDraft(id, academicYear, currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @PostMapping("/events/{id}/step")
    public String step(@PathVariable Long id, @RequestParam ActivityEventStatus to,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime submissionDeadline,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime heldOn,
                       @RequestParam(required = false) String venue,
                       @RequestParam(required = false) Long schoolRepresentativeId,
                       @RequestParam(required = false) String note,
                       RedirectAttributes redirect) {
        StepInput input = new StepInput(instant(submissionDeadline), instant(heldOn), venue, schoolRepresentativeId, note);
        return act(id, redirect, "activities.notice.stepped", "activities.error.step",
                () -> service.step(id, to, input, currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    /** V80: a later deadline while the event is open; the students and mentors it concerns are e-mailed. */
    @PostMapping("/events/{id}/deadline")
    public String extendDeadline(@PathVariable Long id,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime submissionDeadline,
                                 @RequestParam(required = false) String note,
                                 RedirectAttributes redirect) {
        return act(id, redirect, "activities.notice.extended", "activities.error.extend",
                () -> service.extendDeadline(id, instant(submissionDeadline), note,
                        currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    private static Instant instant(LocalDateTime local) {
        return local == null ? null : local.atZone(ZoneId.systemDefault()).toInstant();
    }

    private String act(Long id, RedirectAttributes redirect, String noticeKey, String fallback, Runnable action) {
        try {
            action.run();
            redirect.addFlashAttribute("noticeKey", noticeKey);
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, fallback));
        }
        return "redirect:/activities/events/" + id;
    }
}
