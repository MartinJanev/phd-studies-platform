package mk.ukim.finki.phd.service.admission.impl;

import mk.ukim.finki.phd.model.enumerations.ConditionCode;
import mk.ukim.finki.phd.model.enumerations.ConditionOutcome;
import mk.ukim.finki.phd.eligibility.ConditionResult;
import mk.ukim.finki.phd.eligibility.EligibilityEvaluation;
import mk.ukim.finki.phd.model.enumerations.EligibilityOutcome;
import mk.ukim.finki.phd.model.enumerations.EnglishProofStatus;
import mk.ukim.finki.phd.model.enumerations.HumanDecision;
import mk.ukim.finki.phd.model.enumerations.RejectionReason;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.admission.ApplicationConditionResult;
import mk.ukim.finki.phd.model.admission.PriorEducation;
import mk.ukim.finki.phd.repository.admission.ApplicationConditionResultRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.admission.PriorEducationRepository;
import mk.ukim.finki.phd.model.exceptions.AcademicGateClosedException;
import mk.ukim.finki.phd.service.admission.AcademicReviewService;
import mk.ukim.finki.phd.service.common.ApplicationTransitionService;
import mk.ukim.finki.phd.service.common.ProgrammeAccess;
import mk.ukim.finki.phd.service.common.ProgrammeScope;
import mk.ukim.finki.phd.service.admission.EligibilityService;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class AcademicReviewServiceImpl implements AcademicReviewService {

    private final ApplicationRepository applications;
    private final PriorEducationRepository priorEducations;
    private final ApplicationConditionResultRepository conditionResults;
    private final EligibilityService eligibility;
    private final ApplicationTransitionService transitions;
    private final ProgrammeAccess programmeAccess;

    public AcademicReviewServiceImpl(ApplicationRepository applications,
                                     PriorEducationRepository priorEducations,
                                     ApplicationConditionResultRepository conditionResults,
                                     EligibilityService eligibility,
                                     ApplicationTransitionService transitions,
                                     ProgrammeAccess programmeAccess) {
        this.applications = applications;
        this.priorEducations = priorEducations;
        this.conditionResults = conditionResults;
        this.eligibility = eligibility;
        this.transitions = transitions;
        this.programmeAccess = programmeAccess;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Application> awaitingAcademicReview(ActorRole role, String actorUser) {
        return inScope(applications.findAwaitingAcademicReview(), role, actorUser);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Application> decidedApplications(ActorRole role, String actorUser) {
        return inScope(applications.findDecidedAtAcademicGate(), role, actorUser);
    }

    @Override
    @Transactional(readOnly = true)
    public EligibilityCase caseFor(Long applicationId, ActorRole role, String actorUser) {
        Application application = applications.findByIdForDisplay(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));
        programmeAccess.require(role, actorUser, application);
        List<PriorEducation> priorStudies = priorEducations.findByApplicationId(applicationId);

        // Art. 21 aggregates the same studies two different ways: ЕКТС збирно, просек посебно.
        BigDecimal totalEcts = priorStudies.stream()
                .map(PriorEducation::getEcts)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        Optional<BigDecimal> lowestGpa = priorStudies.stream()
                .map(PriorEducation::getGpa)
                .min(Comparator.naturalOrder());
        boolean englishFromPriorStudies = priorStudies.stream()
                .anyMatch(pe -> Boolean.TRUE.equals(pe.getTaughtInEnglish()));

        Map<ConditionCode, ApplicationConditionResult> stored = new EnumMap<>(ConditionCode.class);
        for (ApplicationConditionResult row : conditionResults.findByApplicationId(applicationId)) {
            stored.put(ConditionCode.valueOf(row.getConditionCode()), row);
        }

        // The form re-opens on what was last decided. Only the outcome per condition is stored,
        // so the human input is read back from it — the mapping is one-to-one in both
        // directions, which is why no extra column is needed.
        EnglishProofStatus english = englishProofFrom(outcomeOf(stored, ConditionCode.U3), englishFromPriorStudies);
        HumanDecision appropriateness = decisionFrom(outcomeOf(stored, ConditionCode.U4));
        HumanDecision additional = decisionFrom(outcomeOf(stored, ConditionCode.U5));
        // Art. 21 exception (RC.8): MET_WITH_EXCEPTION was granted, NOT_MET refused, else open.
        HumanDecision gpaException = decisionFrom(outcomeOf(stored, ConditionCode.U2));

        boolean decisionRecorded = !stored.isEmpty();
        List<ConditionResult> conditions = decisionRecorded
                // Shown exactly as stored, never recomputed: the recorded decision is the legal
                // act, and a later edit to the prior education must not silently rewrite it.
                ? storedConditions(stored)
                // Nothing saved yet. U1–U3 need no human input, so evaluating here turns five
                // identical "not evaluated" rows into the three answers that already exist.
                : eligibility.preview(applicationId, english, appropriateness, additional, gpaException).results();

        return new EligibilityCase(
                application,
                priorStudies,
                totalEcts,
                lowestGpa,
                englishFromPriorStudies,
                conditions,
                ApplicationStatus.UNDER_ACADEMIC_REVIEW.name().equals(application.getStatus()),
                decisionRecorded,
                english,
                appropriateness,
                additional,
                gpaException);
    }

    @Override
    @Transactional
    public EligibilityEvaluation saveAssessment(Long applicationId,
                                                EnglishProofStatus englishProof,
                                                HumanDecision appropriateness,
                                                HumanDecision additionalConditions,
                                                HumanDecision gpaException,
                                                ActorRole role,
                                                String actorUser) {
        requireAtTheGate(applicationId, role, actorUser);
        return eligibility.recordConditions(
                applicationId, englishProof, appropriateness, additionalConditions, gpaException, actorUser);
    }

    @Override
    @Transactional
    public EligibilityEvaluation decide(Long applicationId,
                                        EnglishProofStatus englishProof,
                                        HumanDecision appropriateness,
                                        HumanDecision additionalConditions,
                                        HumanDecision gpaException,
                                        ActorRole role,
                                        String actorUser) {

        requireAtTheGate(applicationId, role, actorUser);

        EligibilityEvaluation evaluation = eligibility.evaluateAndRecord(
                applicationId, englishProof, appropriateness, additionalConditions, gpaException, actorUser);

        Optional<EligibilityOutcome> outcome = evaluation.outcome();
        if (outcome.isEmpty()) {
            // A PENDING condition is not a rejection. The council has saved its work and the
            // application waits at the gate — moving it now would decide the case on the
            // strength of a question nobody has answered yet.
            return evaluation;
        }

        if (outcome.get() == EligibilityOutcome.INELIGIBLE) {
            // Invariant 5: the database requires a structured reason on this edge. The first
            // failed condition is the one recorded; every failure is already persisted per
            // condition by evaluateAndRecord, so nothing is lost by naming one here.
            RejectionReason reason = evaluation.rejectionReasons().stream().findFirst()
                    .orElseThrow(() -> new IllegalStateException(
                            "INELIGIBLE without a rejection reason for application " + applicationId));
            transitions.transition(applicationId, ApplicationStatus.INELIGIBLE, role, actorUser, reason, null);
        } else {
            // ELIGIBLE and ELIGIBLE_WITH_EXCEPTION are the same status: the Art. 21 7.50 route
            // qualifies HOW someone is eligible, and the status column deliberately does not
            // carry it (open-regulatory-questions.md, "ELIGIBLE_WITH_EXCEPTION is an outcome,
            // not a status"). It stays visible on the U2 condition row.
            transitions.transition(applicationId, ApplicationStatus.ELIGIBLE, role, actorUser);
        }
        return evaluation;
    }

    /**
     * The gate is open only while the application is at it. Both writing paths check it:
     * evaluateAndRecord OVERWRITES the stored condition results, and the status guard would
     * not catch a second save — V2 returns early when the new status equals the old, so
     * re-deciding an already decided application would quietly rewrite the record of what the
     * совет decided and report success.
     *
     * <p>The programme check comes first and is not optional for saveAssessment: that path
     * makes no transition, so V36's database guard never sees it.
     */
    private void requireAtTheGate(Long applicationId, ActorRole role, String actorUser) {
        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));
        programmeAccess.require(role, actorUser, application);
        if (!ApplicationStatus.UNDER_ACADEMIC_REVIEW.name().equals(application.getStatus())) {
            throw new AcademicGateClosedException(application.getStatus());
        }
    }

    /** The queue and the decided list, narrowed to the programmes this actor is assigned to. */
    private List<Application> inScope(List<Application> all, ActorRole role, String actorUser) {
        ProgrammeScope scope = programmeAccess.scopeOf(role, actorUser);
        return all.stream()
                .filter(a -> scope.covers(a.getCallStudyProgram().getStudyProgram().getId()))
                .toList();
    }

    private static ConditionOutcome outcomeOf(Map<ConditionCode, ApplicationConditionResult> stored,
                                              ConditionCode code) {
        ApplicationConditionResult row = stored.get(code);
        return row == null ? null : ConditionOutcome.valueOf(row.getOutcome());
    }

    /** The stored rows as condition results, so the screen can show the reason beside the outcome. */
    private static List<ConditionResult> storedConditions(Map<ConditionCode, ApplicationConditionResult> stored) {
        List<ConditionResult> results = new ArrayList<>();
        for (ConditionCode code : ConditionCode.values()) {
            ApplicationConditionResult row = stored.get(code);
            if (row == null) {
                continue;
            }
            ConditionOutcome outcome = ConditionOutcome.valueOf(row.getOutcome());
            results.add(outcome == ConditionOutcome.NOT_MET
                    ? ConditionResult.notMet(code, RejectionReason.valueOf(row.getReasonCode()))
                    : new ConditionResult(code, outcome, null));
        }
        return results;
    }

    private static EnglishProofStatus englishProofFrom(ConditionOutcome u3, boolean provenByPriorStudies) {
        if (u3 == null) {
            return provenByPriorStudies ? EnglishProofStatus.PROVEN : EnglishProofStatus.UNVERIFIED;
        }
        return switch (u3) {
            case MET, MET_WITH_EXCEPTION -> EnglishProofStatus.PROVEN;
            case NOT_MET -> EnglishProofStatus.NOT_PROVEN;
            case PENDING -> EnglishProofStatus.UNVERIFIED;
        };
    }

    private static HumanDecision decisionFrom(ConditionOutcome outcome) {
        if (outcome == null) {
            return HumanDecision.PENDING;
        }
        return switch (outcome) {
            case MET, MET_WITH_EXCEPTION -> HumanDecision.APPROVED;
            case NOT_MET -> HumanDecision.REJECTED;
            case PENDING -> HumanDecision.PENDING;
        };
    }
}
