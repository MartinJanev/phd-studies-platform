package mk.ukim.finki.phd.model.enumerations;

/**
 * The overall eligibility outcome (spec: "системот мора да генерира јасен исход").
 * Mirrors {@code application.eligibility_outcome} (V4, decision D5): this is an
 * outcome, not a status.
 */
public enum EligibilityOutcome {
    ELIGIBLE,
    ELIGIBLE_WITH_EXCEPTION,
    INELIGIBLE
}
