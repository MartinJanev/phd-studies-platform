package mk.ukim.finki.phd.web.mentor;

import mk.ukim.finki.phd.service.CurrentUser;
import mk.ukim.finki.phd.service.MentorService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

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
        if (!currentUser.isMentor()) {
            model.addAttribute("notAMentor", true);
            model.addAttribute("applications", java.util.List.of());
            model.addAttribute("consents", java.util.List.of());
            return "mentor/candidates";
        }

        model.addAttribute("applications", mentors.candidatesFor(me));
        model.addAttribute("consents", mentors.consentsFor(me));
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
