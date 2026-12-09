package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.eligibility.ConditionResult;
import mk.ukim.finki.phd.eligibility.EligibilityEvaluation;
import mk.ukim.finki.phd.model.enumerations.EnglishProofStatus;
import mk.ukim.finki.phd.model.enumerations.HumanDecision;
import mk.ukim.finki.phd.model.enumerations.RejectionReason;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.admission.PriorEducation;
import mk.ukim.finki.phd.model.enumerations.ActorRole;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * The academic gate (Art. 21–22; spec Фаза 3): are U1–U5 met for this candidate?
 *
 * <p>The rules themselves live in the pure {@code eligibility} package and are applied by
 * {@link EligibilityService}. This service is the workflow around them — it assembles what
 * the screen shows, records the human decisions, and moves the application when the
 * evaluation is conclusive.
 *
 * <p><strong>Who acts here is deliberately not fixed.</strong> The specification gives the
 * academic check to the координатор in one place and to the совет in another, so V12 grants
 * the transitions to both. Callers pass the role from {@code CurrentUser}; nothing in this
 * service names one.
 *
 * <p><strong>Every method takes the actor</strong>, the reading ones included. A role bound
 * to a study programme (V36 — today the координатор) sees and decides only the candidatures
 * of its own programmes: the lists are filtered, and a single case outside them is refused
 * with {@code AccessDeniedException}.
 */
public interface AcademicReviewService {

    /** Applications waiting at the academic gate, oldest first — those this actor may review. */
    List<Application> awaitingAcademicReview(ActorRole role, String actorUser);

    /**
     * Applications this gate has already ruled on, most recently decided first. Once decided
     * an application leaves the queue, and without this there is no way back to read the
     * reasoning — only the URL.
     */
    List<Application> decidedApplications(ActorRole role, String actorUser);

    /** Everything the eligibility screen renders for one application. */
    EligibilityCase caseFor(Long applicationId, ActorRole role, String actorUser);

    /**
     * Record what has been assessed so far, and leave the application at the gate.
     *
     * <p>This exists because assessing a condition and concluding a candidature are different
     * acts. A candidate who fails U1 outright is going to be rejected — but the совет may
     * still want U3, U4 and U5 on the record before that happens, and under a single
     * save-and-conclude button they never get the chance: the first save closes the gate and
     * freezes the untouched conditions at PENDING forever. Which is exactly what happened to
     * the first application reviewed this way.
     *
     * <p>Nothing is transitioned and no overall outcome is written, so this can be done as
     * many times as the reviewer likes.
     */
    EligibilityEvaluation saveAssessment(Long applicationId,
                                         EnglishProofStatus englishProof,
                                         HumanDecision appropriateness,
                                         HumanDecision additionalConditions,
                                         HumanDecision gpaException,
                                         ActorRole role,
                                         String actorUser);

    /**
     * Record the human decisions, evaluate all five conditions, and move the application if
     * the result is conclusive.
     *
     * <ul>
     *   <li>{@code ELIGIBLE} or {@code ELIGIBLE_WITH_EXCEPTION} → {@code → ELIGIBLE} (T5);</li>
     *   <li>{@code INELIGIBLE} → {@code → INELIGIBLE} (T6) carrying the first structured
     *       {@link RejectionReason}, which the database requires (invariant 5);</li>
     *   <li>still undecided → <em>no transition.</em> The application stays at the gate and
     *       the screen shows what is outstanding. A PENDING condition is not a rejection.</li>
     * </ul>
     *
     * @return the evaluation, so the caller can tell the three cases apart
     */
    EligibilityEvaluation decide(Long applicationId,
                                 EnglishProofStatus englishProof,
                                 HumanDecision appropriateness,
                                 HumanDecision additionalConditions,
                                 HumanDecision gpaException,
                                 ActorRole role,
                                 String actorUser);

    /**
     * One candidate's case at the academic gate.
     *
     * <p>The three derived numbers are the ones Art. 21 actually turns on, and they are
     * aggregated <em>differently over the same studies</em>: ECTS is summed across cycles
     * ("збирно"), while the просек must clear the bar on every cycle separately ("посебно"),
     * so the figure that decides U2 is the <em>lowest</em> one, never an average. Showing an
     * average here would be showing a number the regulation never uses.
     *
     * @param totalEcts      summed across all prior studies — Art. 21's «збирно»
     * @param lowestGpa      the worst per-cycle просек — Art. 21's «посебно»; empty when no
     *                       prior study is recorded
     * @param englishFromPriorStudies whether a prior degree was taught in English, which is
     *                       one of the accepted U3 proofs and needs no external certificate
     * @param conditions     the five conditions with their outcome and, where they failed,
     *                       the structured reason
     * @param open           whether the application is still AT the gate. When it is not, the
     *                       screen is history: the decision has been made and the form must not
     *                       be offered, because saving would overwrite the recorded result
     * @param decisionRecorded whether {@code conditions} is the stored decision or a live
     *                       preview. Before anything is saved the screen would otherwise show
     *                       five identical "not evaluated" rows, when U1–U3 are computable
     *                       from the data alone. A preview is not a legal act and the screen
     *                       says so; a recorded decision is shown exactly as it was stored,
     *                       never recomputed, so later edits to the prior education cannot
     *                       silently rewrite what the council actually decided.
     */
    record EligibilityCase(Application application,
                           List<PriorEducation> priorStudies,
                           BigDecimal totalEcts,
                           Optional<BigDecimal> lowestGpa,
                           boolean englishFromPriorStudies,
                           List<ConditionResult> conditions,
                           boolean open,
                           boolean decisionRecorded,
                           EnglishProofStatus recordedEnglishProof,
                           HumanDecision recordedAppropriateness,
                           HumanDecision recordedAdditionalConditions,
                           HumanDecision recordedGpaException) {
    }
}
