package mk.ukim.finki.phd.web.activities.student;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.service.activities.ConferenceSessionService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * A42.5c: the student's own conference записник, the copy for their досие (Art. 42(4)). The
 * student acts as CANDIDATE on their own submission, which the service checks.
 */
@Controller
public class MyConferenceMinutesController {

    private final ConferenceSessionService service;
    private final CurrentUser currentUser;

    public MyConferenceMinutesController(ConferenceSessionService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping("/my/activities/{id}/minutes")
    public String minutes(@PathVariable Long id, Model model) {
        model.addAttribute("minutes", service.minutes(id, ActorRole.CANDIDATE, currentUser.requireUsername()));
        return "commissions/minutes";
    }
}
