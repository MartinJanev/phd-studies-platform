package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.CommissionStatus;

/**
 * The only way an Art. 42 commission changes status: the app side of V73's guard, copied from
 * {@code ActivitySubmissionTransitionService}. It supplies the actor; the database decides
 * whether the move is legal from {@code commission_allowed_transition}, checks the composition,
 * records who proposed or approved it, and writes the history. An illegal move surfaces as
 * {@link mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException}.
 */
public interface CommissionTransitionService {

    /** @param note optional; required by the database where the edge {@code requires_reason} */
    void transition(Long commissionId, CommissionStatus toStatus, ActorRole role, String actorUser, String note);
}
