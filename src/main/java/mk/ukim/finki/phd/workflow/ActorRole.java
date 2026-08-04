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
    DOCTORAL_BOARD,

    /**
     * Unrestricted: may perform any transition (V10). For administration and demos —
     * notably resetting an application to an earlier state, which no ordinary role can do
     * because the regulations contain no such move. Still audited like any other role.
     */
    SYSTEM_ADMIN
}
