package mk.ukim.finki.phd.workflow;

/**
 * The roles that can drive an application status transition. {@link #name()} matches a
 * code in {@code actor_role} (V2), which {@code allowed_transition} keys on.
 */
public enum ActorRole {
    CANDIDATE,
    ADMIN_OFFICE,
    COORDINATOR,
    SP_COUNCIL,
    DOCTORAL_BOARD
}
