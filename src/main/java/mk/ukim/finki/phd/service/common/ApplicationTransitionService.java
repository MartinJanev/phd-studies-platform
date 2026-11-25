package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.enumerations.RejectionReason;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;

/**
 * Performs guarded status transitions on an application.
 *
 * <p>This is the app-side of the V2 database guard, and the <em>only</em> way the
 * application should change status. It does not decide whether a transition is legal —
 * the database does, from {@code allowed_transition} — it supplies the acting role and
 * user the guard requires, and lets the trigger validate the move and write the audit
 * row. An illegal move surfaces as {@link mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException}.
 */
public interface ApplicationTransitionService {

    /**
     * Move an application to {@code toStatus} as {@code role}/{@code actorUser}.
     *
     * @param reason structured reason; required by the database for transitions that
     *               record one (e.g. → INELIGIBLE), otherwise may be null
     * @param note   optional free-text note recorded alongside the structured reason
     */
    void transition(Long applicationId,
                    ApplicationStatus toStatus,
                    ActorRole role,
                    String actorUser,
                    RejectionReason reason,
                    String note);

    /**
     * Convenience for transitions that need no structured reason.
     *
     * <p>Deliberately abstract, NOT a {@code default} method that delegates: a default
     * method calling the other overload would invoke it on {@code this}, bypassing the
     * Spring proxy — so {@code @Transactional} would not apply, the transaction-scoped
     * actor settings would be discarded, and the database guard would reject every move
     * for having no actor.
     */
    void transition(Long applicationId, ApplicationStatus toStatus, ActorRole role, String actorUser);
}
