package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.AppUserStudyProgramRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.Set;

/**
 * Which study programmes an actor may act on (V36, TX.9).
 *
 * <p>A координатор is the coordinator <em>of a programme</em>, and Art. 32(2) has the договор
 * signed by the раководител <em>of the programme</em>. This is where a service asks whether
 * the person in front of it is that programme's.
 *
 * <p>No role is named here. Which roles are bound to a programme is the
 * {@code actor_role.programme_scoped} column, and who is bound to what is
 * {@code app_user_study_program} — the same two tables the database guards read, so the
 * service and the trigger cannot drift apart. The rules, in order:
 * <ol>
 *   <li>a role that is not programme-scoped is unrestricted;</li>
 *   <li>a scoped role under a username that is not an account: nothing (deny by default);</li>
 *   <li>the role-switching demo account (V10): unrestricted;</li>
 *   <li>otherwise exactly the assigned programmes — none assigned means none.</li>
 * </ol>
 *
 * <p>Services call this themselves rather than trusting the controller to: the URL rules
 * are a coarse outer gate, and a check a caller can forget is not a check.
 */
@Component
public class ProgrammeAccess {

    private final AppUserRepository users;
    private final AppUserStudyProgramRepository assignments;

    public ProgrammeAccess(AppUserRepository users, AppUserStudyProgramRepository assignments) {
        this.users = users;
        this.assignments = assignments;
    }

    @Transactional(readOnly = true)
    public ProgrammeScope scopeOf(ActorRole role, String username) {
        if (role == null || !assignments.isProgrammeScoped(role.name()).orElse(false)) {
            return ProgrammeScope.everything();
        }
        Optional<AppUser> user = username == null ? Optional.empty() : users.findByUsernameIgnoreCase(username);
        if (user.isEmpty()) {
            return ProgrammeScope.only(Set.of());
        }
        if (Boolean.TRUE.equals(user.get().getCanActAsAnyRole())) {
            return ProgrammeScope.everything();
        }
        return ProgrammeScope.only(assignments.findStudyProgramIdsByAppUserId(user.get().getId()));
    }

    /** Refuse unless this actor may act on the application's programme. Call inside a transaction. */
    public void require(ActorRole role, String username, Application application) {
        scopeOf(role, username).require(application.getCallStudyProgram().getStudyProgram().getId());
    }
}
