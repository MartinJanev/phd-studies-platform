package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import org.springframework.context.annotation.ScopedProxyMode;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

/**
 * The role the signed-in user is currently acting as, for accounts allowed to switch
 * (see V10). Session-scoped: switching affects only that person's browser session.
 *
 * <p>This does NOT bypass anything. Whatever role is chosen, the database guard still
 * decides whether the move is legal for it — switching to ADMIN_OFFICE lets you do the
 * admin office's transitions, and no others. It exists so one person can walk the whole
 * procedure without five logins.
 */
@Component
@SessionScope(proxyMode = ScopedProxyMode.TARGET_CLASS)
public class ActingRole {

    private ActorRole role;

    public ActorRole get() {
        return role;
    }

    public void set(ActorRole role) {
        this.role = role;
    }

    public void clear() {
        this.role = null;
    }
}
