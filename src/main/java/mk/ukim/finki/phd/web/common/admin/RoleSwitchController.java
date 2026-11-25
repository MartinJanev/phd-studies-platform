package mk.ukim.finki.phd.web.common.admin;

import mk.ukim.finki.phd.service.common.ActingRole;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/** Switches which role the signed-in account acts as (V10). */
@Controller
public class RoleSwitchController {

    private final ActingRole actingRole;
    private final CurrentUser currentUser;

    public RoleSwitchController(ActingRole actingRole, CurrentUser currentUser) {
        this.actingRole = actingRole;
        this.currentUser = currentUser;
    }

    @PostMapping("/switch-role")
    public String switchRole(@RequestParam ActorRole role,
                             @RequestHeader(value = "Referer", required = false) String referer) {
        // Only an account flagged in the database may switch — never trust the form alone.
        if (currentUser.maySwitchRole()) {
            actingRole.set(role);
        }
        return "redirect:" + (referer != null ? referer : "/");
    }
}
