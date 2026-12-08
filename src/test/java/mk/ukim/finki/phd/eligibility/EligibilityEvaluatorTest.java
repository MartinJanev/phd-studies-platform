package mk.ukim.finki.phd.eligibility;

import mk.ukim.finki.phd.model.enumerations.ConditionCode;
import mk.ukim.finki.phd.model.enumerations.ConditionOutcome;
import mk.ukim.finki.phd.model.enumerations.EligibilityOutcome;
import mk.ukim.finki.phd.model.enumerations.EnglishProofStatus;
import mk.ukim.finki.phd.model.enumerations.HumanDecision;
import mk.ukim.finki.phd.model.enumerations.RejectionReason;
import mk.ukim.finki.phd.model.enumerations.StudyKind;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pure unit tests for the eligibility rules — no Spring, no database. Covers each of
 * U1–U5 across its outcomes and the overall ELIGIBLE / ELIGIBLE_WITH_EXCEPTION /
 * INELIGIBLE aggregation (testing mandate).
 */
class EligibilityEvaluatorTest {

    private final EligibilityEvaluator evaluator = new EligibilityEvaluator();

    // ---- helpers ----------------------------------------------------------
    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    /** Standard INF thresholds, exception granted (7.50). */
    private static ProgrammeThresholds withException() {
        return new ProgrammeThresholds(bd("300"), bd("360"), bd("8.00"), Optional.of(bd("7.50")), "B2");
    }

    /** Standard thresholds, no exception (like KNI). */
    private static ProgrammeThresholds noException() {
        return new ProgrammeThresholds(bd("300"), bd("360"), bd("8.00"), Optional.empty(), "B2");
    }

    private static PriorStudy study(StudyKind kind, String ects, String gpa, boolean english) {
        return new PriorStudy(kind, bd(ects), bd(gpa), english);
    }

    private ConditionResult u1(EligibilityInputs in) { return evaluator.evaluateU1(in); }
    private ConditionResult u2(EligibilityInputs in) { return evaluator.evaluateU2(in); }
    private ConditionResult u3(EligibilityInputs in) { return evaluator.evaluateU3(in); }

    // ---- U1: prior education / ECTS --------------------------------------
    @Nested
    class U1_PriorEducation {

        @Test
        void met_via_second_cycle_when_cycles_sum_to_threshold() {
            var in = EligibilityInputs.of(List.of(
                    study(StudyKind.FIRST_CYCLE, "180", "9.0", false),
                    study(StudyKind.SECOND_CYCLE, "120", "9.0", false)), withException());
            assertThat(u1(in).outcome()).isEqualTo(ConditionOutcome.MET);
        }

        @Test
        void met_via_integrated_at_360() {
            var in = EligibilityInputs.of(List.of(
                    study(StudyKind.INTEGRATED, "360", "9.0", false)), withException());
            assertThat(u1(in).outcome()).isEqualTo(ConditionOutcome.MET);
        }

        @Test
        void met_via_regulated_profession() {
            var in = EligibilityInputs.of(List.of(
                    study(StudyKind.REGULATED_PROFESSION, "300", "9.0", false)), withException());
            assertThat(u1(in).outcome()).isEqualTo(ConditionOutcome.MET);
        }

        @Test
        void met_via_old_system_postgraduate() {
            var in = EligibilityInputs.of(List.of(
                    study(StudyKind.OLD_SYSTEM_POSTGRADUATE, "0", "9.0", false)), withException());
            assertThat(u1(in).outcome()).isEqualTo(ConditionOutcome.MET);
        }

        @Test
        void not_met_first_cycle_only() {
            var in = EligibilityInputs.of(List.of(
                    study(StudyKind.FIRST_CYCLE, "180", "9.0", false)), withException());
            var r = u1(in);
            assertThat(r.outcome()).isEqualTo(ConditionOutcome.NOT_MET);
            assertThat(r.reason()).isEqualTo(RejectionReason.INSUFFICIENT_ECTS);
        }

        @Test
        void not_met_second_cycle_but_combined_below_threshold() {
            var in = EligibilityInputs.of(List.of(
                    study(StudyKind.FIRST_CYCLE, "150", "9.0", false),
                    study(StudyKind.SECOND_CYCLE, "120", "9.0", false)), withException()); // 270 < 300
            assertThat(u1(in).outcome()).isEqualTo(ConditionOutcome.NOT_MET);
        }

        @Test
        void not_met_integrated_below_360() {
            var in = EligibilityInputs.of(List.of(
                    study(StudyKind.INTEGRATED, "300", "9.0", false)), withException());
            assertThat(u1(in).outcome()).isEqualTo(ConditionOutcome.NOT_MET);
        }
    }

    // ---- U2: GPA per cycle (посебно), Art. 21 ----------------------------
    @Nested
    class U2_Gpa {

        @Test
        void met_when_both_cycles_clear_the_bar() {
            var in = EligibilityInputs.of(List.of(
                    study(StudyKind.FIRST_CYCLE, "180", "8.10", false),
                    study(StudyKind.SECOND_CYCLE, "120", "9.20", false)), withException());
            assertThat(u2(in).outcome()).isEqualTo(ConditionOutcome.MET);
        }

        @Test
        void the_headline_case_worst_cycle_below_8_falls_in_the_exception_band() {
            // cycle I 7.90 + cycle II 9.10: average 8.50 would pass a naive check, but
            // посебно takes 7.90 -> below 8.00, above 7.50 -> the exception band. Art. 21
            // grants it only „доколку се исполнети дополнителните услови“, which the совет
            // judges — so until it has, U2 is PENDING, not met (RC.8).
            var in = EligibilityInputs.of(List.of(
                    study(StudyKind.FIRST_CYCLE, "180", "7.90", false),
                    study(StudyKind.SECOND_CYCLE, "120", "9.10", false)), withException());
            assertThat(u2(in).outcome()).isEqualTo(ConditionOutcome.PENDING);
        }

        private EligibilityInputs inTheBand(HumanDecision gpaException) {
            return new EligibilityInputs(List.of(
                    study(StudyKind.FIRST_CYCLE, "180", "7.90", false),
                    study(StudyKind.SECOND_CYCLE, "120", "9.10", false)),
                    withException(), EnglishProofStatus.PROVEN, HumanDecision.APPROVED,
                    HumanDecision.APPROVED, gpaException);
        }

        @Test
        void the_exception_is_granted_when_the_council_finds_its_conditions_met() {
            assertThat(u2(inTheBand(HumanDecision.APPROVED)).outcome())
                    .isEqualTo(ConditionOutcome.MET_WITH_EXCEPTION);
        }

        @Test
        void and_refused_when_it_does_not() {
            var r = u2(inTheBand(HumanDecision.REJECTED));
            assertThat(r.outcome()).isEqualTo(ConditionOutcome.NOT_MET);
            assertThat(r.reason()).isEqualTo(RejectionReason.INSUFFICIENT_GPA);
        }

        @Test
        void a_gpa_that_clears_the_bar_needs_no_decision() {
            var in = new EligibilityInputs(List.of(study(StudyKind.SECOND_CYCLE, "300", "8.50", false)),
                    withException(), EnglishProofStatus.PROVEN, HumanDecision.APPROVED,
                    HumanDecision.APPROVED, HumanDecision.REJECTED);
            assertThat(u2(in).outcome()).isEqualTo(ConditionOutcome.MET);
        }

        @Test
        void same_case_is_not_met_when_the_programme_grants_no_exception() {
            var in = EligibilityInputs.of(List.of(
                    study(StudyKind.FIRST_CYCLE, "180", "7.90", false),
                    study(StudyKind.SECOND_CYCLE, "120", "9.10", false)), noException());
            var r = u2(in);
            assertThat(r.outcome()).isEqualTo(ConditionOutcome.NOT_MET);
            assertThat(r.reason()).isEqualTo(RejectionReason.INSUFFICIENT_GPA);
        }

        @Test
        void not_met_when_worst_cycle_is_below_even_the_exception_floor() {
            var in = EligibilityInputs.of(List.of(
                    study(StudyKind.FIRST_CYCLE, "180", "7.40", false),
                    study(StudyKind.SECOND_CYCLE, "120", "9.10", false)), withException());
            assertThat(u2(in).outcome()).isEqualTo(ConditionOutcome.NOT_MET);
        }

        @Test
        void exactly_at_the_bar_is_met() {
            var in = EligibilityInputs.of(List.of(
                    study(StudyKind.SECOND_CYCLE, "300", "8.00", false)), withException());
            assertThat(u2(in).outcome()).isEqualTo(ConditionOutcome.MET);
        }
    }

    // ---- U3: English -----------------------------------------------------
    @Nested
    class U3_English {

        @Test
        void met_by_a_diploma_taught_in_english() {
            var in = new EligibilityInputs(List.of(
                    study(StudyKind.SECOND_CYCLE, "300", "9.0", true)),
                    withException(), EnglishProofStatus.UNVERIFIED, null, null);
            assertThat(u3(in).outcome()).isEqualTo(ConditionOutcome.MET);
        }

        @Test
        void met_by_a_verified_external_proof() {
            var in = new EligibilityInputs(List.of(
                    study(StudyKind.SECOND_CYCLE, "300", "9.0", false)),
                    withException(), EnglishProofStatus.PROVEN, null, null);
            assertThat(u3(in).outcome()).isEqualTo(ConditionOutcome.MET);
        }

        @Test
        void not_met_when_proof_reviewed_and_insufficient() {
            var in = new EligibilityInputs(List.of(
                    study(StudyKind.SECOND_CYCLE, "300", "9.0", false)),
                    withException(), EnglishProofStatus.NOT_PROVEN, null, null);
            assertThat(u3(in).reason()).isEqualTo(RejectionReason.NO_ENGLISH_PROOF);
        }

        @Test
        void pending_when_unverified() {
            var in = EligibilityInputs.of(List.of(
                    study(StudyKind.SECOND_CYCLE, "300", "9.0", false)), withException());
            assertThat(u3(in).outcome()).isEqualTo(ConditionOutcome.PENDING);
        }
    }

    // ---- U4 / U5: human decisions ----------------------------------------
    @Nested
    class HumanDecisions {

        private EligibilityInputs with(HumanDecision u4, HumanDecision u5) {
            return new EligibilityInputs(List.of(study(StudyKind.SECOND_CYCLE, "300", "9.0", true)),
                    withException(), EnglishProofStatus.PROVEN, u4, u5);
        }

        @Test
        void u4_maps_decision_to_outcome() {
            assertThat(evaluator.evaluateU4(with(HumanDecision.APPROVED, HumanDecision.APPROVED)).outcome())
                    .isEqualTo(ConditionOutcome.MET);
            assertThat(evaluator.evaluateU4(with(HumanDecision.REJECTED, HumanDecision.APPROVED)).reason())
                    .isEqualTo(RejectionReason.PRIOR_STUDIES_NOT_APPROPRIATE);
            assertThat(evaluator.evaluateU4(with(HumanDecision.PENDING, HumanDecision.APPROVED)).outcome())
                    .isEqualTo(ConditionOutcome.PENDING);
        }

        @Test
        void u5_defaults_to_met_when_unspecified() {
            var in = EligibilityInputs.of(List.of(study(StudyKind.SECOND_CYCLE, "300", "9.0", true)), withException());
            assertThat(evaluator.evaluateU5(in).outcome()).isEqualTo(ConditionOutcome.MET);
        }

        @Test
        void u5_rejected_carries_its_reason() {
            assertThat(evaluator.evaluateU5(with(HumanDecision.APPROVED, HumanDecision.REJECTED)).reason())
                    .isEqualTo(RejectionReason.ADDITIONAL_CONDITIONS_UNMET);
        }
    }

    // ---- overall aggregation ---------------------------------------------
    @Nested
    class Overall {

        private EligibilityInputs full(String gpa1, String gpa2, HumanDecision u4, HumanDecision u5) {
            return new EligibilityInputs(List.of(
                    study(StudyKind.FIRST_CYCLE, "180", gpa1, true),
                    study(StudyKind.SECOND_CYCLE, "120", gpa2, false)),
                    withException(), EnglishProofStatus.PROVEN, u4, u5);
        }

        @Test
        void eligible_when_everything_is_met() {
            var e = evaluator.evaluate(full("9.0", "9.0", HumanDecision.APPROVED, HumanDecision.APPROVED));
            assertThat(e.outcome()).contains(EligibilityOutcome.ELIGIBLE);
            assertThat(e.isFullyDecided()).isTrue();
            assertThat(e.rejectionReasons()).isEmpty();
        }

        @Test
        void eligible_with_exception_when_u2_is_by_exception() {
            var e = evaluator.evaluate(new EligibilityInputs(List.of(
                    study(StudyKind.FIRST_CYCLE, "180", "7.90", true),
                    study(StudyKind.SECOND_CYCLE, "120", "9.10", false)),
                    withException(), EnglishProofStatus.PROVEN, HumanDecision.APPROVED,
                    HumanDecision.APPROVED, HumanDecision.APPROVED));
            assertThat(e.outcome()).contains(EligibilityOutcome.ELIGIBLE_WITH_EXCEPTION);
        }

        @Test
        void ineligible_when_a_condition_fails_and_reasons_are_collected() {
            var e = evaluator.evaluate(full("7.40", "9.10", HumanDecision.APPROVED, HumanDecision.APPROVED));
            assertThat(e.outcome()).contains(EligibilityOutcome.INELIGIBLE);
            assertThat(e.rejectionReasons()).containsExactly(RejectionReason.INSUFFICIENT_GPA);
        }

        @Test
        void undecided_while_a_condition_is_pending_and_nothing_failed() {
            var e = evaluator.evaluate(full("9.0", "9.0", HumanDecision.PENDING, HumanDecision.APPROVED));
            assertThat(e.isFullyDecided()).isFalse();
            assertThat(e.outcome()).isEmpty();
        }

        @Test
        void a_failure_dominates_a_pending() {
            // U1 fails (first cycle only) and U4 pending -> INELIGIBLE, not undecided.
            var in = new EligibilityInputs(List.of(study(StudyKind.FIRST_CYCLE, "180", "9.0", true)),
                    withException(), EnglishProofStatus.PROVEN, HumanDecision.PENDING, HumanDecision.APPROVED);
            assertThat(evaluator.evaluate(in).outcome()).contains(EligibilityOutcome.INELIGIBLE);
        }
    }

    // ---- invariants -------------------------------------------------------
    @Nested
    class Invariants {

        @Test
        void condition_result_requires_a_reason_exactly_when_not_met() {
            assertThatThrownBy(() -> new ConditionResult(ConditionCode.U1, ConditionOutcome.NOT_MET, null))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new ConditionResult(ConditionCode.U1, ConditionOutcome.MET, RejectionReason.INSUFFICIENT_ECTS))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void thresholds_reject_an_exception_stricter_than_the_rule() {
            assertThatThrownBy(() -> new ProgrammeThresholds(bd("300"), bd("360"), bd("8.00"), Optional.of(bd("8.50")), "B2"))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
