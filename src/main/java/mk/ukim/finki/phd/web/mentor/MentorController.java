package mk.ukim.finki.phd.web.mentor;

import mk.ukim.finki.phd.model.MentorConsent;
import mk.ukim.finki.phd.service.CurrentUser;
import mk.ukim.finki.phd.service.MentorService;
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
    private final CurrentUser currentUser;

    public MentorController(MentorService mentors, CurrentUser currentUser) {
        this.mentors = mentors;
        this.currentUser = currentUser;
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

    @PostMapping("/candidates/{id}/consent")
    public String consent(@PathVariable Long id,
                          @RequestParam String stage,
                          @RequestParam(defaultValue = "true") boolean granted,
                          @RequestParam(required = false) String note,
                          RedirectAttributes redirect) {
        try {
            mentors.recordConsent(id, currentUser.requireUsername(), stage, granted, note);
            redirect.addFlashAttribute("notice", "Согласноста е зачувана.");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/mentor/candidates";
    }
}
