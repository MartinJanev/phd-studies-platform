package mk.ukim.finki.phd.eligibility;

import java.util.List;
import java.util.Objects;
import mk.ukim.finki.phd.model.enumerations.EnglishProofStatus;
import mk.ukim.finki.phd.model.enumerations.HumanDecision;

/**
 * Everything the evaluator needs — the auto-computable data (prior studies, thresholds)
 * and the human inputs for the conditions that are not auto-computable (U3 external
 * proof, U4 appropriateness, U5 additional conditions, and the совет's judgement of the
 * conditions of the Art. 21 GPA exception).
 *
 * <p>Nulls are normalised to sensible defaults: no external English proof means
 * {@code UNVERIFIED} (U3 pending), an unstated appropriateness means {@code PENDING} (U4
 * awaits the council), and unstated additional conditions mean {@code APPROVED} — a
 * programme that defines no U5 conditions cannot fail them. An unstated exception decision
 * means {@code PENDING}: Art. 21 grants the exception only once the совет finds its
 * conditions met (RC.8, V48), so it is never granted by default.
 */
public record EligibilityInputs(
        List<PriorStudy> priorStudies,
        ProgrammeThresholds thresholds,
        EnglishProofStatus externalEnglishProof,
        HumanDecision appropriateness,
        HumanDecision additionalConditions,
        HumanDecision gpaException) {

    public EligibilityInputs {
        Objects.requireNonNull(thresholds, "thresholds");
        priorStudies = priorStudies == null ? List.of() : List.copyOf(priorStudies);
        externalEnglishProof = externalEnglishProof == null ? EnglishProofStatus.UNVERIFIED : externalEnglishProof;
        appropriateness = appropriateness == null ? HumanDecision.PENDING : appropriateness;
        additionalConditions = additionalConditions == null ? HumanDecision.APPROVED : additionalConditions;
        gpaException = gpaException == null ? HumanDecision.PENDING : gpaException;
    }

    /** Without a decision on the GPA exception — it stays PENDING. */
    public EligibilityInputs(List<PriorStudy> priorStudies, ProgrammeThresholds thresholds,
                             EnglishProofStatus externalEnglishProof, HumanDecision appropriateness,
                             HumanDecision additionalConditions) {
        this(priorStudies, thresholds, externalEnglishProof, appropriateness, additionalConditions, null);
    }

    /** Convenience for the common auto-only case: just studies and thresholds. */
    public static EligibilityInputs of(List<PriorStudy> priorStudies, ProgrammeThresholds thresholds) {
        return new EligibilityInputs(priorStudies, thresholds, null, null, null, null);
    }
}
