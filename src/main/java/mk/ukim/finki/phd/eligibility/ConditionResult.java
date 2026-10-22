package mk.ukim.finki.phd.eligibility;

import java.util.Objects;
import mk.ukim.finki.phd.model.enumerations.ConditionCode;
import mk.ukim.finki.phd.model.enumerations.ConditionOutcome;
import mk.ukim.finki.phd.model.enumerations.RejectionReason;

/**
 * The result of evaluating one condition. Carries a {@link RejectionReason} exactly when
 * the outcome is {@code NOT_MET} — the same invariant the schema enforces on
 * {@code application_condition_result} (V4, invariant 5).
 */
public record ConditionResult(ConditionCode condition, ConditionOutcome outcome, RejectionReason reason) {

    public ConditionResult {
        Objects.requireNonNull(condition, "condition");
        Objects.requireNonNull(outcome, "outcome");
        boolean notMet = outcome == ConditionOutcome.NOT_MET;
        if (notMet == (reason == null)) {
            throw new IllegalArgumentException(
                    "a reason must be present iff the outcome is NOT_MET (" + condition + " " + outcome + ")");
        }
    }

    public static ConditionResult met(ConditionCode c) {
        return new ConditionResult(c, ConditionOutcome.MET, null);
    }

    public static ConditionResult metWithException(ConditionCode c) {
        return new ConditionResult(c, ConditionOutcome.MET_WITH_EXCEPTION, null);
    }

    public static ConditionResult notMet(ConditionCode c, RejectionReason reason) {
        return new ConditionResult(c, ConditionOutcome.NOT_MET, Objects.requireNonNull(reason, "reason"));
    }

    public static ConditionResult pending(ConditionCode c) {
        return new ConditionResult(c, ConditionOutcome.PENDING, null);
    }
}
