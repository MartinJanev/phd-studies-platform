package mk.ukim.finki.phd.service;

import mk.ukim.finki.phd.eligibility.EligibilityEvaluation;
import mk.ukim.finki.phd.eligibility.EnglishProofStatus;
import mk.ukim.finki.phd.eligibility.HumanDecision;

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

    EligibilityEvaluation evaluateAndRecord(
            Long applicationId,
            EnglishProofStatus externalEnglishProof,
            HumanDecision appropriateness,
            HumanDecision additionalConditions,
            String evaluatedBy);
}
