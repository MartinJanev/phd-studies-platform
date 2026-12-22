package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.enumerations.ActivityEventStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;

/**
 * The only way an Art. 42 event changes status: the app side of V59's guard, copied from
 * {@code ApplicationTransitionService}. It supplies the actor; the database decides whether
 * the move is legal, from {@code activity_event_allowed_transition}, and writes the history.
 * An illegal move surfaces as {@link mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException}.
 */
public interface ActivityEventTransitionService {

    /** @param note optional; required by the database where the edge {@code requires_reason} */
    void transition(Long eventId, ActivityEventStatus toStatus, ActorRole role, String actorUser, String note);

    /**
     * Move an OPEN event's submission deadline later (V83). The database checks it, refusing with
     * {@code activity_event_deadline_tg}, and keeps the extension with {@code note} as its reason.
     */
    void extendDeadline(Long eventId, java.time.Instant newDeadline, ActorRole role, String actorUser, String note);
}
