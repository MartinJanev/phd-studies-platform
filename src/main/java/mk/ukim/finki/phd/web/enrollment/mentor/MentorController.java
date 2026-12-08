package mk.ukim.finki.phd.web.enrollment.mentor;

import mk.ukim.finki.phd.web.common.ErrorKeys;
import mk.ukim.finki.phd.model.admission.MentorConsent;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.admission.MentorService;
import mk.ukim.finki.phd.service.enrollment.SubjectEnrolmentService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Ментор: преглед на кандидати за менторство, давање согласност (Art. 31). */
@Controller
@RequestMapping("/mentor")
public class MentorController {

    private final MentorService mentors;
    private final SubjectEnrolmentService subjects;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public MentorController(MentorService mentors, SubjectEnrolmentService subjects,
                            CurrentUser currentUser, ErrorKeys errorKeys) {
        this.mentors = mentors;
        this.subjects = subjects;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    @GetMapping("/candidates")
    public String candidates(Model model) {
        String me = currentUser.requireUsername();

        // An account that may act as any role holds the MENTOR authority without being a
        // mentor — it has no mentor record, so there is nothing to show. Say so instead
        // of letting the service throw.
        boolean notAMentor = !currentUser.isMentor();
        // Always set it: a template negating an absent attribute fails on null.
        model.addAttribute("notAMentor", notAMentor);
        model.addAttribute("applications", notAMentor ? java.util.List.of() : mentors.candidatesFor(me));
        List<MentorConsent> consents = notAMentor ? List.of() : mentors.consentsFor(me);
        model.addAttribute("consents", consents);
        // The stage each candidate's row should open on: whichever one this mentor last
        // recorded for them. Submitting used to drop the select back to INITIAL, so a mentor
        // working through FINAL consents had to re-pick FINAL on every single row.
        // By decidedAt, not list order: findByApplicationId carries no ORDER BY, and
        // mentor_consent_app_stage_uq (V3) caps it at one INITIAL and one FINAL per
        // application, so "the later of the two" is well defined.
        Map<Long, MentorConsent> latest = new HashMap<>();
        for (MentorConsent c : consents) {
            latest.merge(c.getApplication().getId(), c,
                    (kept, incoming) -> incoming.getDecidedAt().isAfter(kept.getDecidedAt()) ? incoming : kept);
        }
        Map<Long, String> lastStage = new HashMap<>();
        latest.forEach((applicationId, consent) -> lastStage.put(applicationId, consent.getStage()));
        model.addAttribute("lastStage", lastStage);
        return "mentor/candidates";
    }

    /**
     * Запишување предмети: the mentor picks and signs this candidate's subjects.
     * Reachable only from the конечна листа onward — the service and the V24
     * trigger both enforce that, so a hand-typed URL gets the same refusal.
     */
    @GetMapping("/candidates/{id}/subjects")
    public String subjects(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        try {
            model.addAttribute("selection", subjects.selectionFor(id, currentUser.requireUsername()));
            return "mentor/subjects";
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "mentor.error.subjects"));
            return "redirect:/mentor/candidates";
        }
    }

    @PostMapping("/candidates/{id}/subjects/add")
    public String addSubject(@PathVariable Long id,
                             @RequestParam Long courseId,
                             @RequestParam short semester,
                             RedirectAttributes redirect) {
        return runOnSubjects(id, redirect, "subject.added",
                () -> subjects.addCourse(id, courseId, semester, currentUser.requireUsername()));
    }

    @PostMapping("/candidates/{id}/subjects/remove")
    public String removeSubject(@PathVariable Long id,
                                @RequestParam Long courseId,
                                RedirectAttributes redirect) {
        return runOnSubjects(id, redirect, "subject.removed",
                () -> subjects.removeCourse(id, courseId, currentUser.requireUsername()));
    }

    @PostMapping("/candidates/{id}/subjects/{enrolmentId}/sign")
    public String signSubject(@PathVariable Long id,
                              @PathVariable Long enrolmentId,
                              RedirectAttributes redirect) {
        return runOnSubjects(id, redirect, "subject.signed",
                () -> subjects.sign(enrolmentId, currentUser.requireUsername()));
    }

    @PostMapping("/candidates/{id}/subjects/{enrolmentId}/unsign")
    public String unsignSubject(@PathVariable Long id,
                                @PathVariable Long enrolmentId,
                                RedirectAttributes redirect) {
        return runOnSubjects(id, redirect, "subject.signature-withdrawn",
                () -> subjects.withdrawSignature(enrolmentId, currentUser.requireUsername()));
    }

    @PostMapping("/candidates/{id}/subjects/sign-all")
    public String signAllSubjects(@PathVariable Long id, RedirectAttributes redirect) {
        return runOnSubjects(id, redirect, "subject.signed-all",
                () -> subjects.signAll(id, currentUser.requireUsername()));
    }

    /**
     * The service raises message keys rather than prose, so the flash carries a key the
     * template resolves. A refusal from the database (V25's selection rules) is prose, not a
     * key, and used to render as ??…??; ErrorKeys passes the service's keys through and
     * answers anything else with a key of its own.
     */
    private String runOnSubjects(Long id, RedirectAttributes redirect, String okKey, Runnable action) {
        try {
            action.run();
            redirect.addFlashAttribute("noticeKey", okKey);
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "mentor.error.subjectAction"));
        }
        return "redirect:/mentor/candidates/" + id + "/subjects";
    }

    @PostMapping("/candidates/{id}/consent")
    public String consent(@PathVariable Long id,
                          @RequestParam String stage,
                          @RequestParam(defaultValue = "true") boolean granted,
                          @RequestParam(required = false) String note,
                          RedirectAttributes redirect) {
        try {
            mentors.recordConsent(id, currentUser.requireUsername(), stage, granted, note);
            redirect.addFlashAttribute("noticeKey", "mentor.notice.consentSaved");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "mentor.error.consent"));
        }
        return "redirect:/mentor/candidates";
    }
}
