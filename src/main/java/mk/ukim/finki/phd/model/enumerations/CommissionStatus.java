package mk.ukim.finki.phd.model.enumerations;

/**
 * Statuses of an Art. 42 commission (V77). Which moves are legal, for which role and kind of
 * activity, is the database's {@code commission_allowed_transition} (open question #9).
 */
public enum CommissionStatus {
    DRAFT,
    PROPOSED,
    APPROVED
}
