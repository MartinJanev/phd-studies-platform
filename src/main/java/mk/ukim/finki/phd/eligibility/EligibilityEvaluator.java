package mk.ukim.finki.phd.eligibility;

import java.math.BigDecimal;
import java.util.List;
import mk.ukim.finki.phd.model.enumerations.ConditionCode;
import mk.ukim.finki.phd.model.enumerations.HumanDecision;
import mk.ukim.finki.phd.model.enumerations.RejectionReason;
import mk.ukim.finki.phd.model.enumerations.StudyKind;

/**
 * Evaluates the doctoral eligibility conditions U1–U5 (Art. 21, 23). Pure, stateless,
 * and free of Spring/JPA/DB — a design constraint on the eligibility
 * rules, so this runs fast and in isolation.
 *
 * <p>U1–U3 are computed from the prior studies and the programme thresholds. U4
 * (appropriateness — the council, Art. 23(1)) and U5 (additional conditions) are human
 * decisions passed in and reflected as-is. Every threshold comes from
 * {@link ProgrammeThresholds}; no legal number is hardcoded here.
 */
public final class EligibilityEvaluator {

    /** Evaluate all five conditions and return them together with the overall outcome. */
    public EligibilityEvaluation evaluate(EligibilityInputs in) {
        return new EligibilityEvaluation(List.of(
                evaluateU1(in),
                evaluateU2(in),
                evaluateU3(in),
                evaluateU4(in),
                evaluateU5(in)));
    }

    /**
     * U1 — appropriate prior education / sufficient ECTS (Art. 21). Met by any accepted
     * route: a completed second cycle with cycles I+II summing to ≥ ectsMin (збирно);
     * integrated studies ≥ ectsMinIntegrated; a regulated profession ≥ ectsMin; or
     * old-system postgraduate studies (recognised, Art. 21).
     */
    ConditionResult evaluateU1(EligibilityInputs in) {
        List<PriorStudy> studies = in.priorStudies();
        BigDecimal ectsMin = in.thresholds().ectsMin();

        boolean secondCyclePath = has(studies, StudyKind.SECOND_CYCLE)
                && atLeast(sumEcts(studies, StudyKind.FIRST_CYCLE, StudyKind.SECOND_CYCLE), ectsMin);
        boolean integratedPath = studies.stream()
                .anyMatch(s -> s.kind() == StudyKind.INTEGRATED
                        && atLeast(s.ects(), in.thresholds().ectsMinIntegrated()));
        boolean regulatedPath = studies.stream()
                .anyMatch(s -> s.kind() == StudyKind.REGULATED_PROFESSION && atLeast(s.ects(), ectsMin));
        boolean oldSystemPath = has(studies, StudyKind.OLD_SYSTEM_POSTGRADUATE);

        boolean met = secondCyclePath || integratedPath || regulatedPath || oldSystemPath;
        return met ? ConditionResult.met(ConditionCode.U1)
                   : ConditionResult.notMet(ConditionCode.U1, RejectionReason.INSUFFICIENT_ECTS);
    }

    /**
     * U2 — GPA per cycle, посебно (Art. 21). Every prior study must clear gpaMin on its
     * own, so the test is the worst (minimum) GPA. If it falls short but the programme
     * grants the Art. 21 exception and the worst GPA still clears that floor, the result
     * is MET_WITH_EXCEPTION. A naive average is deliberately NOT used — it would admit
     * candidates the regulation excludes.
     */
    ConditionResult evaluateU2(EligibilityInputs in) {
        List<PriorStudy> studies = in.priorStudies();
        if (studies.isEmpty()) {
            return ConditionResult.notMet(ConditionCode.U2, RejectionReason.INSUFFICIENT_GPA);
        }
        BigDecimal worst = studies.stream()
                .map(PriorStudy::gpa)
                .reduce(studies.get(0).gpa(), (a, b) -> a.compareTo(b) <= 0 ? a : b);

        if (atLeast(worst, in.thresholds().gpaMin())) {
            return ConditionResult.met(ConditionCode.U2);
        }
        boolean inTheBand = in.thresholds().gpaMinException()
                .map(floor -> atLeast(worst, floor))
                .orElse(false);
        if (!inTheBand) {
            return ConditionResult.notMet(ConditionCode.U2, RejectionReason.INSUFFICIENT_GPA);
        }
        // Art. 21: „само по исклучок, доколку се исполнети дополнителните услови утврдени од
        // советот“ — the floor only opens the question; the совет answers it (RC.8).
        return switch (in.gpaException()) {
            case APPROVED -> ConditionResult.metWithException(ConditionCode.U2);
            case REJECTED -> ConditionResult.notMet(ConditionCode.U2, RejectionReason.INSUFFICIENT_GPA);
            case PENDING -> ConditionResult.pending(ConditionCode.U2);
        };
    }

    /**
     * U3 — English at B2 or equivalent (Art. 21). Proven automatically if any prior
     * degree was taught in English; otherwise the external proof status decides
     * (UNVERIFIED leaves U3 pending).
     */
    ConditionResult evaluateU3(EligibilityInputs in) {
        boolean byDiploma = in.priorStudies().stream().anyMatch(PriorStudy::taughtInEnglish);
        if (byDiploma) {
            return ConditionResult.met(ConditionCode.U3);
        }
        return switch (in.externalEnglishProof()) {
            case PROVEN -> ConditionResult.met(ConditionCode.U3);
            case NOT_PROVEN -> ConditionResult.notMet(ConditionCode.U3, RejectionReason.NO_ENGLISH_PROOF);
            case UNVERIFIED -> ConditionResult.pending(ConditionCode.U3);
        };
    }

    /** U4 — appropriateness of prior studies: the council's decision (Art. 23(1)). */
    ConditionResult evaluateU4(EligibilityInputs in) {
        return fromDecision(ConditionCode.U4, in.appropriateness(), RejectionReason.PRIOR_STUDIES_NOT_APPROPRIATE);
    }

    /** U5 — additional per-programme conditions (Art. 23(2)). */
    ConditionResult evaluateU5(EligibilityInputs in) {
        return fromDecision(ConditionCode.U5, in.additionalConditions(), RejectionReason.ADDITIONAL_CONDITIONS_UNMET);
    }

    private static ConditionResult fromDecision(ConditionCode code, HumanDecision decision, RejectionReason onReject) {
        return switch (decision) {
            case APPROVED -> ConditionResult.met(code);
            case REJECTED -> ConditionResult.notMet(code, onReject);
            case PENDING -> ConditionResult.pending(code);
        };
    }

    private static boolean has(List<PriorStudy> studies, StudyKind kind) {
        return studies.stream().anyMatch(s -> s.kind() == kind);
    }

    private static BigDecimal sumEcts(List<PriorStudy> studies, StudyKind... kinds) {
        List<StudyKind> wanted = List.of(kinds);
        return studies.stream()
                .filter(s -> wanted.contains(s.kind()))
                .map(PriorStudy::ects)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** a >= b, comparing by value (scale-insensitive). */
    private static boolean atLeast(BigDecimal a, BigDecimal b) {
        return a.compareTo(b) >= 0;
    }
}
