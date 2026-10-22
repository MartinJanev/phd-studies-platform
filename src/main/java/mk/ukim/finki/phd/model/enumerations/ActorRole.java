package mk.ukim.finki.phd.model.enumerations;

/**
 * The roles that can drive an application status transition. {@link #name()} matches a
 * code in {@code actor_role} (V2), which {@code allowed_transition} keys on.
 */
public enum ActorRole {
    CANDIDATE,
    ADMIN_OFFICE,
    COORDINATOR,

    /**
     * Ментор. Grants initial consent when a candidate applies and final consent after
     * admission (Art. 31). Performs no status transition of its own — consent is recorded
     * on mentor_consent, and the council's/board's transitions depend on it.
     */
    MENTOR,

    SP_COUNCIL,
    DOCTORAL_BOARD,

    /**
     * Unrestricted: may perform any transition (V10). For administration and demos —
     * notably resetting an application to an earlier state, which no ordinary role can do
     * because the regulations contain no such move. Still audited like any other role.
     */
    SYSTEM_ADMIN
}
