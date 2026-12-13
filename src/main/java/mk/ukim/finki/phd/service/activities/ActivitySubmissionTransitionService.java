package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.enumerations.ActivitySubmissionStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;

/**
 * The only way an Art. 42 submission changes status: the app side of V60's guard, copied from
 * {@code ApplicationTransitionService}. It supplies the actor; the database decides whether
 * the move is legal, from {@code activity_submission_allowed_transition}, and writes the history.
 * An illegal move surfaces as {@link mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException}.
 */
public interface ActivitySubmissionTransitionService {

    /** @param note optional; required by the database where the edge {@code requires_reason} */
    void transition(Long submissionId, ActivitySubmissionStatus toStatus, ActorRole role, String actorUser, String note);
}
