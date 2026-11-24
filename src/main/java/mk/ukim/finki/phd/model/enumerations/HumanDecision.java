package mk.ukim.finki.phd.model.enumerations;

/**
 * A human decision fed into the evaluator for the conditions that are not
 * auto-computable: U4 (appropriateness of prior studies — the council, Art. 23(1)) and
 * U5 (additional per-programme conditions). {@code PENDING} leaves the condition
 * undecided.
 */
public enum HumanDecision {
    APPROVED,
    REJECTED,
    PENDING
}
