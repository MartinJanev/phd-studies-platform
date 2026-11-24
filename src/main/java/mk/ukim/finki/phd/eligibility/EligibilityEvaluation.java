package mk.ukim.finki.phd.eligibility;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import mk.ukim.finki.phd.model.enumerations.ConditionCode;
import mk.ukim.finki.phd.model.enumerations.ConditionOutcome;
import mk.ukim.finki.phd.model.enumerations.EligibilityOutcome;
import mk.ukim.finki.phd.model.enumerations.RejectionReason;

/**
 * The evaluated result across all five conditions, and the overall outcome derived from
 * them. The aggregation matches the schema's consistency trigger (V4):
 *
 * <ul>
 *   <li>any condition {@code NOT_MET} → {@link EligibilityOutcome#INELIGIBLE};</li>
 *   <li>otherwise any condition {@code PENDING} → undecided ({@link Optional#empty()});</li>
 *   <li>otherwise any {@code MET_WITH_EXCEPTION} → {@code ELIGIBLE_WITH_EXCEPTION};</li>
 *   <li>otherwise → {@code ELIGIBLE}.</li>
 * </ul>
 */
public record EligibilityEvaluation(List<ConditionResult> results) {

    public EligibilityEvaluation {
        Objects.requireNonNull(results, "results");
        results = List.copyOf(results);
    }

    public boolean isFullyDecided() {
        return results.stream().noneMatch(r -> r.outcome() == ConditionOutcome.PENDING);
    }

    /**
     * The overall outcome, or empty when it cannot yet be concluded because a condition
     * is still {@code PENDING} and nothing has failed.
     */
    public Optional<EligibilityOutcome> outcome() {
        if (hasAny(ConditionOutcome.NOT_MET)) {
            return Optional.of(EligibilityOutcome.INELIGIBLE);
        }
        if (!isFullyDecided()) {
            return Optional.empty();
        }
        if (hasAny(ConditionOutcome.MET_WITH_EXCEPTION)) {
            return Optional.of(EligibilityOutcome.ELIGIBLE_WITH_EXCEPTION);
        }
        return Optional.of(EligibilityOutcome.ELIGIBLE);
    }

    /** The structured reasons for every failed condition (invariant 5). */
    public List<RejectionReason> rejectionReasons() {
        return results.stream()
                .filter(r -> r.outcome() == ConditionOutcome.NOT_MET)
                .map(ConditionResult::reason)
                .toList();
    }

    public ConditionResult result(ConditionCode code) {
        return results.stream()
                .filter(r -> r.condition() == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("no result for " + code));
    }

    private boolean hasAny(ConditionOutcome outcome) {
        return results.stream().anyMatch(r -> r.outcome() == outcome);
    }
}
