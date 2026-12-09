package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.eligibility.EligibilityEvaluation;
import mk.ukim.finki.phd.model.enumerations.EnglishProofStatus;
import mk.ukim.finki.phd.model.enumerations.HumanDecision;

/**
 * Evaluates an application's eligibility and records the result. Bridges the pure
 * {@code eligibility} rules to the database: it reads the application's prior education
 * and the programme thresholds, runs the evaluator, and persists the per-condition
 * results ({@code application_condition_result}) and the overall outcome
 * ({@code application.eligibility_outcome}).
 *
 * <p>The auto-computable conditions (U1–U3) come from the data; the human decisions —
 * U3 external English proof, U4 appropriateness (the council), U5 additional conditions —
 * are supplied by the caller.
 */
public interface EligibilityService {

    /**
     * Evaluate without recording anything — what the conditions <em>would</em> be for these
     * inputs. Used by the review screen so a case that has never been saved still shows the
     * computable conditions (U1–U3) instead of five blank rows.
     *
     * <p>Deliberately separate from {@link #evaluateAndRecord}: an evaluation nobody has
     * saved is not a legal act, must write no audit trail, and must never be mistaken for
     * the recorded decision.
     */
    EligibilityEvaluation preview(Long applicationId,
                                  EnglishProofStatus externalEnglishProof,
                                  HumanDecision appropriateness,
                                  HumanDecision additionalConditions,
                                  HumanDecision gpaException);

    /**
     * Record the per-condition results <em>without</em> concluding the application.
     *
     * <p>Assessing a condition and deciding a candidature are two different acts, and a
     * reviewer needs to do the first several times before the second. This writes the five
     * condition rows and deliberately leaves {@code application.eligibility_outcome} unset —
     * so a half-finished assessment cannot make the application look decided, and cannot
     * desync the status from the outcome (TASKS.md TX.10; since V38 the database refuses a
     * transaction that ends with an outcome on an application still at the gate).
     */
    EligibilityEvaluation recordConditions(Long applicationId,
                                           EnglishProofStatus externalEnglishProof,
                                           HumanDecision appropriateness,
                                           HumanDecision additionalConditions,
                                           HumanDecision gpaException,
                                           String evaluatedBy);

    EligibilityEvaluation evaluateAndRecord(
            Long applicationId,
            EnglishProofStatus externalEnglishProof,
            HumanDecision appropriateness,
            HumanDecision additionalConditions,
            HumanDecision gpaException,
            String evaluatedBy);
}
