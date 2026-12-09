package mk.ukim.finki.phd.service.admission.impl;

import mk.ukim.finki.phd.model.enumerations.ConditionOutcome;
import mk.ukim.finki.phd.eligibility.ConditionResult;
import mk.ukim.finki.phd.eligibility.EligibilityEvaluation;
import mk.ukim.finki.phd.eligibility.EligibilityEvaluator;
import mk.ukim.finki.phd.eligibility.EligibilityInputs;
import mk.ukim.finki.phd.model.enumerations.EligibilityOutcome;
import mk.ukim.finki.phd.model.enumerations.EnglishProofStatus;
import mk.ukim.finki.phd.model.enumerations.HumanDecision;
import mk.ukim.finki.phd.eligibility.PriorStudy;
import mk.ukim.finki.phd.eligibility.ProgrammeThresholds;
import mk.ukim.finki.phd.model.enumerations.StudyKind;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.admission.ApplicationConditionResult;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.repository.admission.ApplicationConditionResultRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.admission.PriorEducationRepository;
import mk.ukim.finki.phd.service.admission.EligibilityService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
public class EligibilityServiceImpl implements EligibilityService {

    private final ApplicationRepository applications;
    private final PriorEducationRepository priorEducations;
    private final ApplicationConditionResultRepository conditionResults;

    // Stateless and Spring-free by design: the rules stay pure.
    private final EligibilityEvaluator evaluator = new EligibilityEvaluator();

    public EligibilityServiceImpl(ApplicationRepository applications,
                                  PriorEducationRepository priorEducations,
                                  ApplicationConditionResultRepository conditionResults) {
        this.applications = applications;
        this.priorEducations = priorEducations;
        this.conditionResults = conditionResults;
    }

    @Override
    @Transactional
    public EligibilityEvaluation evaluateAndRecord(
            Long applicationId,
            EnglishProofStatus externalEnglishProof,
            HumanDecision appropriateness,
            HumanDecision additionalConditions,
            HumanDecision gpaException,
            String evaluatedBy) {

        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));

        EligibilityEvaluation evaluation = evaluate(
                application, externalEnglishProof, appropriateness, additionalConditions, gpaException);

        Instant now = Instant.now();
        recordConditionResults(application, evaluation, evaluatedBy, now);
        // Flush the per-condition rows first: the application-outcome trigger (V4) checks
        // them, so they must be in the DB before the outcome update runs.
        conditionResults.flush();

        recordOverallOutcome(application, evaluation, evaluatedBy, now);
        return evaluation;
    }

    @Override
    @Transactional
    public EligibilityEvaluation recordConditions(Long applicationId,
                                                  EnglishProofStatus externalEnglishProof,
                                                  HumanDecision appropriateness,
                                                  HumanDecision additionalConditions,
                                                  HumanDecision gpaException,
                                                  String evaluatedBy) {
        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));

        EligibilityEvaluation evaluation = evaluate(
                application, externalEnglishProof, appropriateness, additionalConditions, gpaException);
        recordConditionResults(application, evaluation, evaluatedBy, Instant.now());
        conditionResults.flush();
        // The overall outcome is NOT written here: that is the concluding act, and it belongs
        // with the status transition, not with saving a partial assessment.
        return evaluation;
    }

    @Override
    @Transactional(readOnly = true)
    public EligibilityEvaluation preview(Long applicationId,
                                         EnglishProofStatus externalEnglishProof,
                                         HumanDecision appropriateness,
                                         HumanDecision additionalConditions,
                                         HumanDecision gpaException) {
        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));
        return evaluate(application, externalEnglishProof, appropriateness, additionalConditions, gpaException);
    }

    /** The evaluation itself, shared by the preview and the recording path. */
    private EligibilityEvaluation evaluate(Application application,
                                           EnglishProofStatus externalEnglishProof,
                                           HumanDecision appropriateness,
                                           HumanDecision additionalConditions,
                                           HumanDecision gpaException) {
        EligibilityInputs inputs = new EligibilityInputs(
                loadPriorStudies(application.getId()),
                thresholdsOf(application.getCallStudyProgram()),
                externalEnglishProof, appropriateness, additionalConditions, gpaException);
        return evaluator.evaluate(inputs);
    }

    private List<PriorStudy> loadPriorStudies(Long applicationId) {
        return priorEducations.findByApplicationId(applicationId).stream()
                .map(pe -> new PriorStudy(
                        StudyKind.valueOf(pe.getKind()),
                        pe.getEcts(),
                        pe.getGpa(),
                        Boolean.TRUE.equals(pe.getTaughtInEnglish())))
                .toList();
    }

    private ProgrammeThresholds thresholdsOf(CallStudyProgram csp) {
        return new ProgrammeThresholds(
                csp.getEctsMin(),
                csp.getEctsMinIntegrated(),
                csp.getGpaMin(),
                Optional.ofNullable(csp.getGpaMinException()),
                csp.getEnglishLevelMin());
    }

    private void recordConditionResults(Application application, EligibilityEvaluation evaluation,
                                        String evaluatedBy, Instant now) {
        for (ConditionResult cr : evaluation.results()) {
            String code = cr.condition().name();
            ApplicationConditionResult row = conditionResults
                    .findByApplicationIdAndConditionCode(application.getId(), code)
                    .orElseGet(ApplicationConditionResult::new);

            boolean pending = cr.outcome() == ConditionOutcome.PENDING;
            row.setApplication(application);
            row.setConditionCode(code);
            row.setOutcome(cr.outcome().name());
            row.setReasonCode(cr.reason() == null ? null : cr.reason().name());
            row.setEvaluatedBy(pending ? null : evaluatedBy);
            row.setEvaluatedAt(pending ? null : now);
            conditionResults.save(row);
        }
    }

    private void recordOverallOutcome(Application application, EligibilityEvaluation evaluation,
                                      String evaluatedBy, Instant now) {
        Optional<EligibilityOutcome> outcome = evaluation.outcome();
        if (outcome.isEmpty()) {
            return; // still undecided (a condition is PENDING) — leave the outcome unset
        }
        application.setEligibilityOutcome(outcome.get().name());
        application.setEligibilityEvaluatedBy(evaluatedBy);
        application.setEligibilityEvaluatedAt(now);
        applications.save(application);
    }
}
