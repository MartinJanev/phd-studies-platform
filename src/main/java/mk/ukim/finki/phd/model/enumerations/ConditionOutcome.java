package mk.ukim.finki.phd.model.enumerations;

/**
 * Outcome of a single condition. Mirrors the values used in
 * {@code application_condition_result.outcome} (V4). {@code PENDING} is a condition
 * not yet decided — typically U4 (council) or U3 (proof) awaiting a human.
 */
public enum ConditionOutcome {
    MET,
    MET_WITH_EXCEPTION, // U2 only: the Art. 21 7.50 route, where the programme grants it
    NOT_MET,
    PENDING
}
