package mk.ukim.finki.phd.service;

import mk.ukim.finki.phd.model.AppUser;
import mk.ukim.finki.phd.repository.AppUserRepository;
import mk.ukim.finki.phd.workflow.ActorRole;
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

    public CurrentUser(AppUserRepository users) {
        this.users = users;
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

    /** The acting role, for handing to the transition guard. */
    @Transactional(readOnly = true)
    public Optional<ActorRole> role() {
        return user().map(AppUser::actorRole);
    }

    /** The username, or a failure — for paths that must not proceed anonymously. */
    public String requireUsername() {
        return username().orElseThrow(() ->
                new IllegalStateException("no authenticated user — every status change must record an actor"));
    }
}
