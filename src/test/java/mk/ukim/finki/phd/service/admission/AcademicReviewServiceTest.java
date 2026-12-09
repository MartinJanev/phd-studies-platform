package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.model.enumerations.ConditionCode;
import mk.ukim.finki.phd.model.enumerations.ConditionOutcome;
import mk.ukim.finki.phd.eligibility.EligibilityEvaluation;
import mk.ukim.finki.phd.model.enumerations.EligibilityOutcome;
import mk.ukim.finki.phd.model.enumerations.EnglishProofStatus;
import mk.ukim.finki.phd.model.enumerations.HumanDecision;
import mk.ukim.finki.phd.model.enumerations.RejectionReason;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.exceptions.AcademicGateClosedException;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Slice 3a — the academic gate, against a real PostgreSQL.
 *
 * <p>Not {@code @Transactional}: these tests drive real status transitions, and the point is
 * to see the V2 guard and the audit trail behave, not to roll them back.
 *
 * <p>Candidate 1 is the case the conventions name explicitly — просек 7.90 in the first cycle and
 * 9.10 in the second. Their average is 8.50 and would pass a naive check; Art. 21 takes each
 * cycle "посебно" and rejects. Getting that one wrong admits people the regulation excludes,
 * so it is the first test here.
 */
@SpringBootTest
@Testcontainers
class AcademicReviewServiceTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired AcademicReviewService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired mk.ukim.finki.phd.service.common.AdminService admin;
    @Autowired mk.ukim.finki.phd.service.common.ApplicationTransitionService transitions;
    @Autowired org.springframework.transaction.PlatformTransactionManager txManager;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE application_condition_result, application_status_change, prior_education,
                     application, app_user, call_study_program, candidate, call, study_program
            RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Информатика','Informatics',3,180),
                   (2,'KNI','Компјутерски науки','Computer Science',3,180);

            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (1,'2030/2031','Конкурс','Call','PUBLISHED', DATE '2030-03-01', DATE '2030-10-01',
                    TIMESTAMPTZ '2030-04-30 21:59Z', TIMESTAMPTZ '2030-05-15 10:00Z',
                    TIMESTAMPTZ '2030-05-25 21:59Z', TIMESTAMPTZ '2030-06-10 10:00Z',
                    TIMESTAMPTZ '2030-09-15 21:59Z','ФИНКИ, УКИМ','Просек и релевантност.');

            -- Two programmes on the same конкурс, differing ONLY in whether the Art. 21
            -- exception is granted (csp_call_program_uq means they must be different
            -- programmes, not the same one twice). That is the whole point: 7.60 is ineligible
            -- on КНИ and eligible-with-exception on Информатика, and neither number is in code.
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, gpa_min_exception,
                                            english_level_min, gpa_exception_conditions)
            VALUES (1,1,1,10,60000,300,360,8.00,7.50,'B2','Објавен научен труд од областа.'),
                   (2,1,2,10,60000,300,360,8.00,NULL,'B2',NULL);

            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ана','Стојанова','ana@example.mk', DATE '1998-04-12','MK','NATIONAL_ID','1204998455011'),
                   (2,'Бојан','Петров','bojan@example.mk', DATE '1997-01-10','MK','NATIONAL_ID','1001997455012'),
                   (3,'Вера','Илиева','vera@example.mk', DATE '1996-02-11','MK','NATIONAL_ID','1102996455013'),
                   (4,'Горан','Наумов','goran@example.mk', DATE '1995-03-12','MK','NATIONAL_ID','1203995455014'),
                   (5,'Дарко','Ристов','darko@example.mk', DATE '1994-05-13','MK','NATIONAL_ID','1305994455015');

            -- V36: a координатор acts only on the programmes assigned to them — here КНИ, where
            -- applications 1, 2, 4 and 5 are. Application 3 is on Информатика and is not theirs.
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, active)
            VALUES (1,'koordinator','x','Координатор','k@finki.mk','COORDINATOR',TRUE);
            INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by)
            VALUES (1,2,'test');

            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
            VALUES (1,1,2,'INF-0001','UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2030-04-20 10:00Z'),
                   (2,2,2,'INF-0002','UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2030-04-21 10:00Z'),
                   (3,3,1,'INF-0003','UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2030-04-22 10:00Z'),
                   (4,4,2,'INF-0004','UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2030-04-23 10:00Z'),
                   (5,5,2,'INF-0005','UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2030-04-24 10:00Z');

            -- 1: 300 ECTS сумарно, but 7.90 in the first cycle — the Art. 21 «посебно» case.
            INSERT INTO prior_education (application_id, kind, institution, program_name, ects, gpa,
                                         taught_in_english, completed_on)
            VALUES (1,'FIRST_CYCLE','ФИНКИ','Софтверско инженерство',180,7.90,FALSE, DATE '2020-07-01'),
                   (1,'SECOND_CYCLE','ФИНКИ','Интелигентни системи',120,9.10,FALSE, DATE '2022-09-01'),
            -- 2: comfortably over every threshold, and a degree taught in English (U3 by data)
                   (2,'FIRST_CYCLE','ФИНКИ','Софтверско инженерство',180,9.00,TRUE, DATE '2020-07-01'),
                   (2,'SECOND_CYCLE','ФИНКИ','Интелигентни системи',120,8.50,TRUE, DATE '2022-09-01'),
            -- 3: every cycle at 7.60 — below gpa_min 8.00, above the 7.50 exception floor
                   (3,'FIRST_CYCLE','ФИНКИ','Софтверско инженерство',180,7.60,TRUE, DATE '2020-07-01'),
                   (3,'SECOND_CYCLE','ФИНКИ','Интелигентни системи',120,7.60,TRUE, DATE '2022-09-01'),
            -- 4: fine grades, but only 240 ECTS сумарно against a 300 minimum
                   (4,'FIRST_CYCLE','ФИНКИ','Софтверско инженерство',180,9.00,TRUE, DATE '2020-07-01'),
                   (4,'SECOND_CYCLE','ФИНКИ','Интелигентни системи',60,9.00,TRUE, DATE '2022-09-01'),
            -- 5: every number fine, but nothing taught in English — so U3 rests entirely on
            -- whether an external certificate is accepted
                   (5,'FIRST_CYCLE','ФИНКИ','Софтверско инженерство',180,9.00,FALSE, DATE '2020-07-01'),
                   (5,'SECOND_CYCLE','ФИНКИ','Интелигентни системи',120,9.00,FALSE, DATE '2022-09-01');
            """);
    }

    // ── the queue ───────────────────────────────────────────────────────────────────────

    @Test
    void the_queue_holds_everyone_at_the_academic_gate_and_is_renderable_after_the_transaction() {
        var queue = service.awaitingAcademicReview(ActorRole.SP_COUNCIL, "sovet");

        assertThat(queue).hasSize(5);
        // The queue screen walks these after the transaction closes (open-in-view=false).
        // Touching a REAL field, never an id: an id is served off a lazy proxy without
        // initialising it, which is how this exact bug reached the browser twice already.
        queue.forEach(a -> {
            assertThat(a.getCandidate().getFirstName()).isNotBlank();
            assertThat(a.getCallStudyProgram().getStudyProgram().getName()).isNotBlank();
        });
    }

    // ── what Art. 21 actually computes ──────────────────────────────────────────────────

    @Test
    void ects_is_summed_across_cycles_but_the_gpa_shown_is_the_lowest_never_the_average() {
        var c = service.caseFor(1L, ActorRole.SP_COUNCIL, "sovet");

        // «збирно» — 180 + 120
        assertThat(c.totalEcts()).isEqualByComparingTo(new BigDecimal("300"));
        // «посебно» — the worst cycle, 7.90. Their average is 8.50 and would have passed.
        assertThat(c.lowestGpa()).isPresent();
        assertThat(c.lowestGpa().get()).isEqualByComparingTo(new BigDecimal("7.90"));
        assertThat(c.englishFromPriorStudies()).isFalse();
    }

    @Test
    void an_unsaved_case_previews_u1_to_u3_instead_of_five_blank_rows() {
        var c = service.caseFor(1L, ActorRole.SP_COUNCIL, "sovet");

        assertThat(c.decisionRecorded()).isFalse();
        assertThat(c.conditions()).hasSize(5);
        // U1-U3 need no human input, so they already have answers on arrival.
        assertThat(outcome(c.conditions(), ConditionCode.U1)).isEqualTo(ConditionOutcome.MET);
        assertThat(outcome(c.conditions(), ConditionCode.U2)).isEqualTo(ConditionOutcome.NOT_MET);
        // U4 and U5 are genuinely undecided until a human says otherwise.
        assertThat(outcome(c.conditions(), ConditionCode.U4)).isEqualTo(ConditionOutcome.PENDING);

        // and previewing records nothing — it is not a legal act
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM application_condition_result WHERE application_id = 1", Integer.class))
                .isZero();
        assertThat(status(1L)).isEqualTo("UNDER_ACADEMIC_REVIEW");
    }

    @Test
    void a_failed_condition_carries_its_reason_onto_the_screen() {
        decide(1L, EnglishProofStatus.PROVEN, HumanDecision.APPROVED, HumanDecision.APPROVED, ActorRole.SP_COUNCIL);

        var c = service.caseFor(1L, ActorRole.SP_COUNCIL, "sovet");
        assertThat(c.decisionRecorded()).isTrue();
        var u2 = c.conditions().stream().filter(r -> r.condition() == ConditionCode.U2).findFirst().orElseThrow();
        assertThat(u2.outcome()).isEqualTo(ConditionOutcome.NOT_MET);
        // The screen can now say WHY, not just that it failed.
        assertThat(u2.reason()).isEqualTo(RejectionReason.INSUFFICIENT_GPA);
    }

    @Test
    void a_recorded_decision_is_shown_as_stored_even_if_the_data_changes_underneath_it() {
        decide(1L, EnglishProofStatus.PROVEN, HumanDecision.APPROVED, HumanDecision.APPROVED, ActorRole.SP_COUNCIL);
        assertThat(status(1L)).isEqualTo("INELIGIBLE");

        // Someone corrects the просек afterwards. The recorded decision must not silently
        // rewrite itself — it is the legal act the council performed on the day. Since V29
        // (TX.12) the only way to make that correction is the explicit admin override.
        jdbc.execute("""
                DO $$ BEGIN
                    PERFORM set_config('app.admin_override', 'true', true);
                    UPDATE prior_education SET gpa = 9.50 WHERE application_id = 1 AND kind = 'FIRST_CYCLE';
                END $$""");

        var c = service.caseFor(1L, ActorRole.SP_COUNCIL, "sovet");
        var u2 = c.conditions().stream().filter(r -> r.condition() == ConditionCode.U2).findFirst().orElseThrow();
        assertThat(u2.outcome()).isEqualTo(ConditionOutcome.NOT_MET);
        assertThat(u2.reason()).isEqualTo(RejectionReason.INSUFFICIENT_GPA);
    }

    @Test
    void decided_applications_can_be_found_again_after_they_leave_the_queue() {
        decide(2L, EnglishProofStatus.PROVEN, HumanDecision.APPROVED, HumanDecision.APPROVED, ActorRole.SP_COUNCIL);

        assertThat(service.awaitingAcademicReview(ActorRole.SP_COUNCIL, "sovet")).extracting(a -> a.getId()).doesNotContain(2L);
        var decided = service.decidedApplications(ActorRole.SP_COUNCIL, "sovet");
        assertThat(decided).extracting(a -> a.getId()).contains(2L);
        // renderable after the transaction closes, same rule as the queue
        decided.forEach(a -> assertThat(a.getCandidate().getFirstName()).isNotBlank());
    }

    // ── the three outcomes ──────────────────────────────────────────────────────────────

    @Test
    void a_candidate_meeting_every_condition_becomes_eligible() {
        EligibilityEvaluation evaluation = decide(2L, EnglishProofStatus.PROVEN,
                HumanDecision.APPROVED, HumanDecision.APPROVED, ActorRole.SP_COUNCIL);

        assertThat(evaluation.outcome()).contains(EligibilityOutcome.ELIGIBLE);
        assertThat(status(2L)).isEqualTo("ELIGIBLE");
    }

    @Test
    void the_exception_waits_for_the_council_to_judge_its_conditions() {
        // Art. 21: below 8 but at least 7.5 „само по исклучок, доколку се исполнети
        // дополнителните услови утврдени од советот“. Clearing the floor is not enough (RC.8).
        EligibilityEvaluation pending = service.decide(3L, EnglishProofStatus.PROVEN,
                HumanDecision.APPROVED, HumanDecision.APPROVED, HumanDecision.PENDING,
                ActorRole.SP_COUNCIL, "sovet");
        assertThat(pending.outcome()).isEmpty();
        assertThat(status(3L)).isEqualTo("UNDER_ACADEMIC_REVIEW");

        EligibilityEvaluation refused = service.decide(3L, EnglishProofStatus.PROVEN,
                HumanDecision.APPROVED, HumanDecision.APPROVED, HumanDecision.REJECTED,
                ActorRole.SP_COUNCIL, "sovet");
        assertThat(refused.outcome()).contains(EligibilityOutcome.INELIGIBLE);
        assertThat(status(3L)).isEqualTo("INELIGIBLE");
    }

    @Test
    void the_art_21_exception_route_is_eligible_too_and_shares_the_same_status() {
        // 7.60 clears the programme's 7.50 exception floor but not the ordinary 8.00.
        EligibilityEvaluation evaluation = decide(3L, EnglishProofStatus.PROVEN,
                HumanDecision.APPROVED, HumanDecision.APPROVED, ActorRole.SP_COUNCIL);

        assertThat(evaluation.outcome()).contains(EligibilityOutcome.ELIGIBLE_WITH_EXCEPTION);
        // The exception qualifies HOW they are eligible; the status column does not carry it.
        assertThat(status(3L)).isEqualTo("ELIGIBLE");
    }

    @Test
    void the_worst_cycle_decides_u2_and_a_failing_one_is_rejected_with_a_structured_reason() {
        EligibilityEvaluation evaluation = decide(1L, EnglishProofStatus.PROVEN,
                HumanDecision.APPROVED, HumanDecision.APPROVED, ActorRole.SP_COUNCIL);

        assertThat(evaluation.outcome()).contains(EligibilityOutcome.INELIGIBLE);
        // Only U2 fails: their ECTS is fine and English was accepted. The average of 7.90 and
        // 9.10 is 8.50 and would have passed; Art. 21 takes the lower of the two.
        assertThat(evaluation.rejectionReasons()).containsExactly(RejectionReason.INSUFFICIENT_GPA);
        assertThat(status(1L)).isEqualTo("INELIGIBLE");
        // Invariant 5: the audit row carries the machine-readable reason, not just free text.
        assertThat(reasonRecorded(1L)).isEqualTo("INSUFFICIENT_GPA");
    }

    @Test
    void insufficient_ects_is_rejected_with_its_own_reason() {
        EligibilityEvaluation evaluation = decide(4L, EnglishProofStatus.PROVEN,
                HumanDecision.APPROVED, HumanDecision.APPROVED, ActorRole.SP_COUNCIL);

        assertThat(evaluation.rejectionReasons()).contains(RejectionReason.INSUFFICIENT_ECTS);
        assertThat(status(4L)).isEqualTo("INELIGIBLE");
        assertThat(reasonRecorded(4L)).isEqualTo("INSUFFICIENT_ECTS");
    }

    @Test
    void a_council_rejection_of_u4_is_a_rejection_even_when_the_numbers_are_fine() {
        // Candidate 2 passes U1-U3 outright. U4 is the council's judgement and nothing
        // computes it — Art. 27(1) has them form the list "врз основа на условите".
        EligibilityEvaluation evaluation = decide(2L, EnglishProofStatus.PROVEN,
                HumanDecision.REJECTED, HumanDecision.APPROVED, ActorRole.SP_COUNCIL);

        assertThat(evaluation.rejectionReasons()).contains(RejectionReason.PRIOR_STUDIES_NOT_APPROPRIATE);
        assertThat(status(2L)).isEqualTo("INELIGIBLE");
        assertThat(reasonRecorded(2L)).isEqualTo("PRIOR_STUDIES_NOT_APPROPRIATE");
    }

    @Test
    void unproven_english_is_rejected_with_the_english_reason() {
        // Candidate 5 passes every number; nothing they studied was in English, so U3 rests
        // entirely on the external certificate the reviewer is judging.
        EligibilityEvaluation evaluation = decide(5L, EnglishProofStatus.NOT_PROVEN,
                HumanDecision.APPROVED, HumanDecision.APPROVED, ActorRole.SP_COUNCIL);

        assertThat(evaluation.rejectionReasons()).containsExactly(RejectionReason.NO_ENGLISH_PROOF);
        assertThat(status(5L)).isEqualTo("INELIGIBLE");
        assertThat(reasonRecorded(5L)).isEqualTo("NO_ENGLISH_PROOF");
    }

    @Test
    void a_failing_candidate_can_still_have_the_remaining_conditions_recorded_before_the_verdict() {
        // Application 1 fails U2 outright, so the verdict is already determined. The совет
        // should still be able to put U3, U4 and U5 on the record first — under a single
        // save-and-conclude button the first save closed the gate and froze them at PENDING.
        service.saveAssessment(1L, EnglishProofStatus.UNVERIFIED, HumanDecision.PENDING,
                HumanDecision.PENDING, HumanDecision.PENDING, ActorRole.SP_COUNCIL, "sovet");

        assertThat(status(1L)).isEqualTo("UNDER_ACADEMIC_REVIEW");
        // no overall outcome yet — a partial assessment must not make it look decided
        assertThat(jdbc.queryForObject(
                "SELECT eligibility_outcome FROM application WHERE id = 1", String.class)).isNull();

        // come back and complete the rest, as many times as needed
        service.saveAssessment(1L, EnglishProofStatus.PROVEN, HumanDecision.APPROVED,
                HumanDecision.PENDING, HumanDecision.PENDING, ActorRole.SP_COUNCIL, "sovet");
        service.saveAssessment(1L, EnglishProofStatus.PROVEN, HumanDecision.APPROVED,
                HumanDecision.APPROVED, HumanDecision.PENDING, ActorRole.SP_COUNCIL, "sovet");
        assertThat(status(1L)).isEqualTo("UNDER_ACADEMIC_REVIEW");

        var c = service.caseFor(1L, ActorRole.SP_COUNCIL, "sovet");
        assertThat(outcome(c.conditions(), ConditionCode.U3)).isEqualTo(ConditionOutcome.MET);
        assertThat(outcome(c.conditions(), ConditionCode.U4)).isEqualTo(ConditionOutcome.MET);
        assertThat(outcome(c.conditions(), ConditionCode.U5)).isEqualTo(ConditionOutcome.MET);
        // and the failure is still the failure — recording the rest changes nothing about it
        assertThat(outcome(c.conditions(), ConditionCode.U2)).isEqualTo(ConditionOutcome.NOT_MET);

        // only now conclude, with a complete record behind the rejection
        decide(1L, EnglishProofStatus.PROVEN, HumanDecision.APPROVED, HumanDecision.APPROVED,
                ActorRole.SP_COUNCIL);
        assertThat(status(1L)).isEqualTo("INELIGIBLE");
        assertThat(reasonRecorded(1L)).isEqualTo("INSUFFICIENT_GPA");
    }

    @Test
    void saving_an_assessment_never_transitions_even_when_the_outcome_is_conclusive() {
        // Everything passes for application 2, but saving is not concluding.
        service.saveAssessment(2L, EnglishProofStatus.PROVEN, HumanDecision.APPROVED,
                HumanDecision.APPROVED, HumanDecision.PENDING, ActorRole.SP_COUNCIL, "sovet");

        assertThat(status(2L)).isEqualTo("UNDER_ACADEMIC_REVIEW");
        assertThat(service.awaitingAcademicReview(ActorRole.SP_COUNCIL, "sovet")).extracting(a -> a.getId()).contains(2L);
        assertThat(service.decidedApplications(ActorRole.SP_COUNCIL, "sovet")).extracting(a -> a.getId()).doesNotContain(2L);
    }

    // ── the outcome that is NOT a verdict ───────────────────────────────────────────────

    @Test
    void a_pending_condition_saves_the_work_but_moves_nothing() {
        EligibilityEvaluation evaluation = decide(2L, EnglishProofStatus.PROVEN,
                HumanDecision.PENDING, HumanDecision.APPROVED, ActorRole.SP_COUNCIL);

        assertThat(evaluation.outcome()).isEmpty();
        // Still at the gate. A question nobody has answered is not a rejection.
        assertThat(status(2L)).isEqualTo("UNDER_ACADEMIC_REVIEW");
        assertThat(service.awaitingAcademicReview(ActorRole.SP_COUNCIL, "sovet")).extracting(a -> a.getId()).contains(2L);

        // and the screen re-opens on what was decided, so the reviewer can finish later
        var c = service.caseFor(2L, ActorRole.SP_COUNCIL, "sovet");
        assertThat(c.recordedAppropriateness()).isEqualTo(HumanDecision.PENDING);
        assertThat(c.recordedEnglishProof()).isEqualTo(EnglishProofStatus.PROVEN);
    }

    @Test
    void an_undecided_case_can_be_finished_on_a_second_visit() {
        decide(2L, EnglishProofStatus.PROVEN, HumanDecision.PENDING, HumanDecision.APPROVED, ActorRole.SP_COUNCIL);
        assertThat(status(2L)).isEqualTo("UNDER_ACADEMIC_REVIEW");

        decide(2L, EnglishProofStatus.PROVEN, HumanDecision.APPROVED, HumanDecision.APPROVED, ActorRole.SP_COUNCIL);
        assertThat(status(2L)).isEqualTo("ELIGIBLE");
    }

    @Test
    void a_decided_application_cannot_be_decided_again() {
        decide(2L, EnglishProofStatus.PROVEN, HumanDecision.APPROVED, HumanDecision.APPROVED, ActorRole.SP_COUNCIL);
        assertThat(status(2L)).isEqualTo("ELIGIBLE");

        // The status guard would NOT catch this: V2 returns early when the new status equals
        // the old, so without an explicit gate check the second save would silently overwrite
        // the recorded per-condition results and report success.
        assertThatThrownBy(() -> decide(2L, EnglishProofStatus.NOT_PROVEN,
                HumanDecision.REJECTED, HumanDecision.REJECTED, ActorRole.SP_COUNCIL))
                .isInstanceOf(AcademicGateClosedException.class);

        // the recorded decision is untouched
        assertThat(jdbc.queryForObject("""
                SELECT outcome FROM application_condition_result
                 WHERE application_id = 2 AND condition_code = 'U4'
                """, String.class)).isEqualTo("MET");
        assertThat(status(2L)).isEqualTo("ELIGIBLE");
        assertThat(service.caseFor(2L, ActorRole.SP_COUNCIL, "sovet").open()).isFalse();
    }

    // ── who may act ─────────────────────────────────────────────────────────────────────

    @Test
    void the_coordinator_cannot_conclude_the_academic_check() {
        // Art. 23(1): the совет decides whether prior studies are appropriate. The координатор
        // may prepare the assessment, but concluding it is the совет's act; V39 took back the
        // rows V12 had copied (RC.1).
        assertThatThrownBy(() -> decide(2L, EnglishProofStatus.PROVEN,
                HumanDecision.APPROVED, HumanDecision.APPROVED, ActorRole.COORDINATOR))
                .isInstanceOf(TransitionNotAllowedException.class);

        assertThat(status(2L)).isEqualTo("UNDER_ACADEMIC_REVIEW");
    }

    @Test
    void a_role_with_no_academic_transition_is_refused_by_the_database() {
        assertThatThrownBy(() -> decide(2L, EnglishProofStatus.PROVEN,
                HumanDecision.APPROVED, HumanDecision.APPROVED, ActorRole.ADMIN_OFFICE))
                .isInstanceOf(TransitionNotAllowedException.class);

        assertThat(status(2L)).isEqualTo("UNDER_ACADEMIC_REVIEW");
    }

    // ── TX.10 / V38: the status and the recorded decision cannot disagree ───────────────
    // Application 2 meets every condition; the tests below decide it, then try to pull the
    // status and the outcome apart the way the SYSTEM_ADMIN override used to.

    private void decideTwoEligible() {
        decide(2L, EnglishProofStatus.NOT_PROVEN, HumanDecision.APPROVED, HumanDecision.APPROVED,
                ActorRole.SP_COUNCIL);
        assertThat(status(2L)).isEqualTo("ELIGIBLE");
    }

    private String outcomeOf(Long id) {
        return jdbc.queryForObject("SELECT eligibility_outcome FROM application WHERE id = ?", String.class, id);
    }

    private boolean inQueue(Long id) {
        return service.awaitingAcademicReview(ActorRole.SP_COUNCIL, "sovet").stream()
                .anyMatch(a -> a.getId().equals(id));
    }

    private boolean inDecided(Long id) {
        return service.decidedApplications(ActorRole.SP_COUNCIL, "sovet").stream()
                .anyMatch(a -> a.getId().equals(id));
    }

    /** Raw SQL as SYSTEM_ADMIN, committed — what the override, or psql, would do. */
    private void asAdmin(String sql) {
        new org.springframework.transaction.support.TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.queryForObject("SELECT set_config('app.actor_role', 'SYSTEM_ADMIN', true)", String.class);
            jdbc.queryForObject("SELECT set_config('app.actor_user', 'admin', true)", String.class);
            jdbc.update(sql);
        });
    }

    /** V38 {@code application_status_outcome_tg}: it used to stand in the queue AND the decided list. */
    @Test
    void a_decided_application_cannot_be_moved_back_to_the_gate_with_its_decision() {
        decideTwoEligible();

        assertThatThrownBy(() -> transitions.transition(2L, mk.ukim.finki.phd.model.enumerations.ApplicationStatus.UNDER_ACADEMIC_REVIEW,
                ActorRole.SYSTEM_ADMIN, "admin"))
                .hasStackTraceContaining("still carries the academic decision ELIGIBLE");
        assertThatThrownBy(() -> asAdmin("UPDATE application SET status = 'SUBMITTED' WHERE id = 2"))
                .hasStackTraceContaining("still carries the academic decision ELIGIBLE");
        // The admin screen's path says which way out there is, as a message key.
        assertThatThrownBy(() -> admin.forceStatus(2L, mk.ukim.finki.phd.model.enumerations.ApplicationStatus.UNDER_ACADEMIC_REVIEW, "admin", null))
                .isInstanceOf(IllegalStateException.class).hasMessage("admin.error.decidedNeedsReopen");

        assertThat(status(2L)).isEqualTo("ELIGIBLE");
        assertThat(inQueue(2L)).isFalse();
        assertThat(inDecided(2L)).isTrue();
    }

    /** V38 {@code application_status_outcome_tg}: it used to be in NEITHER list. */
    @Test
    void an_application_cannot_be_made_eligible_without_the_councils_decision() {
        for (String to : new String[]{"ELIGIBLE", "RANKED"}) {
            assertThatThrownBy(() -> asAdmin("UPDATE application SET status = '" + to + "' WHERE id = 2"))
                    .hasStackTraceContaining("recorded no such decision");
        }
        assertThatThrownBy(() -> admin.forceStatus(2L, mk.ukim.finki.phd.model.enumerations.ApplicationStatus.ELIGIBLE, "admin", null))
                .isInstanceOf(IllegalStateException.class).hasMessage("admin.error.outcomeDisagrees");
        assertThat(status(2L)).isEqualTo("UNDER_ACADEMIC_REVIEW");

        // ...nor against it: decided ELIGIBLE, then forced INELIGIBLE.
        decideTwoEligible();
        assertThatThrownBy(() -> asAdmin("UPDATE application SET status = 'INELIGIBLE' WHERE id = 2"))
                .hasStackTraceContaining("is INELIGIBLE but");
        assertThatThrownBy(() -> admin.forceStatus(2L, mk.ukim.finki.phd.model.enumerations.ApplicationStatus.INELIGIBLE, "admin", null))
                .hasMessage("admin.error.outcomeDisagrees");
        assertThat(status(2L)).isEqualTo("ELIGIBLE");
    }

    /** V38 {@code application_outcome_at_gate_tg}: the decision is written at the gate and nowhere else. */
    @Test
    void a_recorded_decision_cannot_be_cleared_or_rewritten_under_a_later_status() {
        decideTwoEligible();

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE application SET eligibility_outcome = NULL, eligibility_evaluated_by = NULL, "
                        + "eligibility_evaluated_at = NULL WHERE id = 2"))
                .hasStackTraceContaining("is decided at the academic gate and may not be changed");

        assertThat(outcomeOf(2L)).isEqualTo("ELIGIBLE");
        assertThat(inDecided(2L)).isTrue();
    }

    /** A saved decision that the status never followed would also be "in both". */
    @Test
    void a_decision_recorded_at_the_gate_must_leave_it_in_the_same_transaction() {
        jdbc.update("INSERT INTO application_condition_result "
                + "(application_id, condition_code, outcome, evaluated_by, evaluated_at) "
                + "SELECT 2, c, 'MET', 'sovet', now() FROM unnest(ARRAY['U1','U2','U3','U4','U5']) AS c");

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE application SET eligibility_outcome = 'ELIGIBLE', eligibility_evaluated_by = 'sovet', "
                        + "eligibility_evaluated_at = now() WHERE id = 2"))
                .hasStackTraceContaining("still carries the academic decision ELIGIBLE");
        assertThat(outcomeOf(2L)).isNull();
    }

    @Test
    void reopening_the_academic_review_withdraws_the_decision_and_returns_the_status_and_records_both() {
        decideTwoEligible();

        admin.reopenAcademicReview(2L, "admin", "  decided on the wrong transcript  ");

        assertThat(status(2L)).isEqualTo("UNDER_ACADEMIC_REVIEW");
        assertThat(outcomeOf(2L)).isNull();
        assertThat(inQueue(2L)).isTrue();
        assertThat(inDecided(2L)).isFalse();
        var audit = jdbc.queryForMap("SELECT from_status, to_status, actor_role, actor_user, note "
                + "FROM application_status_change WHERE application_id = 2 ORDER BY id DESC LIMIT 1");
        assertThat(audit.get("from_status")).isEqualTo("ELIGIBLE");
        assertThat(audit.get("to_status")).isEqualTo("UNDER_ACADEMIC_REVIEW");
        assertThat(audit.get("actor_role")).isEqualTo("SYSTEM_ADMIN");
        assertThat(audit.get("actor_user")).isEqualTo("admin");
        assertThat((String) audit.get("note")).contains("was ELIGIBLE, recorded by sovet")
                .endsWith("decided on the wrong transcript");
        // The working assessment stays, and the совет decides again from the gate.
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM application_condition_result WHERE application_id = 2", Integer.class))
                .isEqualTo(5);
        decideTwoEligible();
        assertThat(inDecided(2L)).isTrue();
    }

    @Test
    void a_reopen_needs_a_reason_and_a_decision_to_withdraw() {
        assertThatThrownBy(() -> admin.reopenAcademicReview(2L, "admin", "mistake"))
                .isInstanceOf(IllegalStateException.class).hasMessage("admin.reopen.error.notDecided");

        decideTwoEligible();
        assertThatThrownBy(() -> admin.reopenAcademicReview(2L, "admin", "   "))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("admin.reopen.error.reason");
        assertThat(status(2L)).isEqualTo("ELIGIBLE");
        assertThat(outcomeOf(2L)).isEqualTo("ELIGIBLE");
    }

    // ── helpers ─────────────────────────────────────────────────────────────────────────

    /** The existing scenarios: where the GPA falls in the exception band, the совет grants it. */
    private EligibilityEvaluation decide(Long id, EnglishProofStatus english,
                                         HumanDecision u4, HumanDecision u5, ActorRole role) {
        return service.decide(id, english, u4, u5, HumanDecision.APPROVED, role,
                role == ActorRole.COORDINATOR ? "koordinator" : "sovet");
    }

    private static ConditionOutcome outcome(java.util.List<mk.ukim.finki.phd.eligibility.ConditionResult> rs,
                                            ConditionCode code) {
        return rs.stream().filter(r -> r.condition() == code).findFirst().orElseThrow().outcome();
    }

    private String status(Long id) {
        return jdbc.queryForObject("SELECT status FROM application WHERE id = ?", String.class, id);
    }

    private String reasonRecorded(Long id) {
        return jdbc.queryForObject("""
                SELECT reason_code FROM application_status_change
                 WHERE application_id = ? AND to_status = 'INELIGIBLE'
                 ORDER BY changed_at DESC LIMIT 1
                """, String.class, id);
    }
}
