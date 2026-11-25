package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * The logged-in user, for code that needs to act as them.
 *
 * <p>This is what makes the audit trail honest: {@link ApplicationTransitionService}
 * requires an actor, and the database refuses a status change without one (invariant 6).
 * Screens take the actor from here, never from a request parameter — otherwise a user
 * could claim to be someone else.
 */
@Component
public class CurrentUser {

    private final AppUserRepository users;
    private final ActingRole actingRole;

    public CurrentUser(AppUserRepository users, ActingRole actingRole) {
        this.users = users;
        this.actingRole = actingRole;
    }

    public Optional<String> username() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return Optional.empty();
        }
        return Optional.ofNullable(auth.getName());
    }

    @Transactional(readOnly = true)
    public Optional<AppUser> user() {
        return username().flatMap(users::findByUsernameIgnoreCase);
    }

    /**
     * The role to act as when calling the transition guard. For an account allowed to
     * switch (V10), this is whatever it has switched to; otherwise the account's own role.
     * The guard still validates the move for that role — switching grants no extra power.
     */
    @Transactional(readOnly = true)
    public Optional<ActorRole> role() {
        return user().map(u -> {
            ActorRole chosen = actingRole.get();
            boolean maySwitch = Boolean.TRUE.equals(u.getCanActAsAnyRole());
            return (maySwitch && chosen != null) ? chosen : u.actorRole();
        });
    }

    /** True when this account may switch roles (shows the switcher in the nav). */
    @Transactional(readOnly = true)
    public boolean maySwitchRole() {
        return user().map(u -> Boolean.TRUE.equals(u.getCanActAsAnyRole())).orElse(false);
    }

    /**
     * True when this account is actually linked to a mentor record. Holding the MENTOR
     * authority is not enough — an account that may act as any role has every authority,
     * but only a real mentor has consents to give.
     */
    @Transactional(readOnly = true)
    public boolean isMentor() {
        return user().map(u -> u.getMentor() != null).orElse(false);
    }

    /** The username, or a failure — for paths that must not proceed anonymously. */
    public String requireUsername() {
        return username().orElseThrow(() ->
                new IllegalStateException("no authenticated user — every status change must record an actor"));
    }
}
