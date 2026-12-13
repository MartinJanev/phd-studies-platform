package mk.ukim.finki.phd.web.activities;

import mk.ukim.finki.phd.service.activities.ActivityMailService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * Who the notifications do not reach (A42.8f). The deliveries of one event are not a page of
 * their own: {@code activities/fragments :: deliveries} belongs on the event's page (A42.1d).
 */
@Controller
@RequestMapping("/activities")
public class ActivityMailController {

    private final ActivityMailService mail;
    private final CurrentUser currentUser;

    public ActivityMailController(ActivityMailService mail, CurrentUser currentUser) {
        this.mail = mail;
        this.currentUser = currentUser;
    }

    @GetMapping("/mentors-without-account")
    public String mentorsWithoutAccount(Model model) {
        model.addAttribute("mentors", mail.mentorsWithoutAccount(
                currentUser.role().orElseThrow(), currentUser.requireUsername()));
        return "activities/mentors-without-account";
    }
}
