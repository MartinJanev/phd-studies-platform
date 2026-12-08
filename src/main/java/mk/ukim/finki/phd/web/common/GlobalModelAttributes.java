package mk.ukim.finki.phd.web.common;

import mk.ukim.finki.phd.service.common.CurrentUser;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Values every template can use — currently the role the user is acting as. */
@ControllerAdvice
public class GlobalModelAttributes {

    private final CurrentUser currentUser;

    public GlobalModelAttributes(CurrentUser currentUser) {
        this.currentUser = currentUser;
    }

    @ModelAttribute("actingRoleNow")
    public String actingRoleNow() {
        return currentUser.role().map(Enum::name).orElse(null);
    }
}
