-- V38__status_agrees_with_its_records.sql
--
-- TX.10. application.status could drift apart from the two records written beside it.
--
-- THE PATTERN. A guard checked a condition at the moment of writing and nothing looked
-- again, so a later change left two records disagreeing. V34 closed one direction of one
-- pair (a досие outliving ENROLLED). This closes the rest:
--
--   status  vs  application.eligibility_outcome   — the совет's decision at the academic gate
--   status  vs  doctoral_student                  — the студентско досие
--
-- WHAT WAS REACHABLE, all of it through the audited SYSTEM_ADMIN override (V10), which
-- moves a status and touches nothing written alongside it:
--
--   * ELIGIBLE -> UNDER_ACADEMIC_REVIEW kept the outcome: the application stood in the
--     совет's queue (keyed on status) AND in its decided list (keyed on the outcome).
--   * SUBMITTED -> ELIGIBLE recorded no outcome, and an outcome could be set to NULL under a
--     decided status: the application was in NEITHER list.
--   * FINAL_ACCEPTED -> ENROLLED opened no досие: an enrolled student with no матичен број.
--
-- THE RULE is reading A of open-regulatory-questions.md #5, the one V34 took: the
-- inconsistent state is REFUSED, never repaired as a side effect. A status dropdown that
-- silently erased the совет's decision would destroy a record of who decided what, when —
-- the same objection V34 raised to cascading away a матичен број. A decision is withdrawn
-- explicitly (AdminService.reopenAcademicReview, SYSTEM_ADMIN only, reason required, the
-- withdrawn outcome written into the audit note); an enrollment is undone explicitly
-- (AdminService.undoEnrollment, V34).
--
-- The Правилник says nothing of either: Art. 23 has the совет decide, Art. 32 has the
-- candidate enrol, and neither is ever described as being taken back. These are integrity
-- rules about our own records, not readings of an article.
--
-- WHY THE STATE CHECKS ARE DEFERRED. Both pairs are written by two statements in one
-- transaction — the outcome and then the status; the status and then the досие (V6's
-- guard 3 wants ENROLLED before the INSERT). No statement-time trigger can demand both. A
-- DEFERRABLE INITIALLY DEFERRED constraint trigger looks once, at COMMIT, at the rows as
-- they finally are, whatever the order they were written in.
--
-- UPDATE ONLY, like V2's guard. A row INSERTed directly at a later status (a fixture, the
-- dev seeder) is not checked until something next changes it.
--
-- NOT COVERED, on purpose.
--   * Statuses from PRELIMINARY_ACCEPTED on carry no rule about the outcome. They are
--     reached by two honest routes — through ELIGIBLE with an ELIGIBLE outcome, or through
--     an accepted appeal (T12/T13) with an INELIGIBLE outcome or, after a T4 rejection for
--     incomplete documents, with none — so no outcome can be called wrong there.
--   * INELIGIBLE with no outcome is legitimate for the same reason: T4 is the служба's
--     rejection and never reaches the academic gate.
--   * application_condition_result. The per-condition rows are the working assessment and
--     may exist without a decision (EligibilityService.recordConditions); V4 already ties
--     the outcome to them when it is written.


-- ---------------------------------------------------------------------------
-- 1. The outcome is written at the academic gate, and nowhere else
-- ---------------------------------------------------------------------------
-- Immediate. The совет decides while the application is UNDER_ACADEMIC_REVIEW (Art. 23), so
-- that is the only status under which the outcome may change — either the row is there
-- before the statement, or it is there after it. This is what refuses clearing an outcome
-- under a later status, which the state check below cannot see for statuses it does not
-- constrain.
CREATE OR REPLACE FUNCTION enforce_outcome_written_at_gate()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.eligibility_outcome IS NOT DISTINCT FROM OLD.eligibility_outcome THEN
        RETURN NEW;
    END IF;
    IF OLD.status <> 'UNDER_ACADEMIC_REVIEW' AND NEW.status <> 'UNDER_ACADEMIC_REVIEW' THEN
        RAISE EXCEPTION
            'the eligibility outcome of application % is decided at the academic gate and may not be changed (% -> %) while its status is %',
            OLD.id, COALESCE(OLD.eligibility_outcome, 'none'), COALESCE(NEW.eligibility_outcome, 'none'),
            NEW.status
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER application_outcome_at_gate_tg
    BEFORE UPDATE ON application
    FOR EACH ROW EXECUTE FUNCTION enforce_outcome_written_at_gate();


-- ---------------------------------------------------------------------------
-- 2. At commit, the status and the outcome agree
-- ---------------------------------------------------------------------------
--   before or at the gate (DRAFT … UNDER_ACADEMIC_REVIEW)  -> no outcome
--   ELIGIBLE, RANKED                                        -> ELIGIBLE or ELIGIBLE_WITH_EXCEPTION
--   INELIGIBLE                                              -> INELIGIBLE, or none (T4)
CREATE OR REPLACE FUNCTION enforce_status_agrees_with_outcome()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_status  TEXT;
    v_outcome TEXT;
BEGIN
    -- The row as it is now, at commit — not as it was when this trigger was queued.
    SELECT status, eligibility_outcome INTO v_status, v_outcome
      FROM application WHERE id = NEW.id;
    IF NOT FOUND THEN
        RETURN NULL;   -- deleted later in the same transaction
    END IF;

    IF v_status IN ('DRAFT', 'SUBMITTED', 'UNDER_ADMINISTRATIVE_REVIEW', 'UNDER_ACADEMIC_REVIEW') THEN
        IF v_outcome IS NOT NULL THEN
            RAISE EXCEPTION
                'application % is % but still carries the academic decision %: reopen the academic review explicitly instead of moving the status',
                NEW.id, v_status, v_outcome
                USING ERRCODE = 'check_violation';
        END IF;
    ELSIF v_status IN ('ELIGIBLE', 'RANKED') THEN
        IF v_outcome IS NULL OR v_outcome NOT IN ('ELIGIBLE', 'ELIGIBLE_WITH_EXCEPTION') THEN
            RAISE EXCEPTION
                'application % is % but the совет recorded no such decision (eligibility outcome: %): it is decided at the academic gate (Art. 23)',
                NEW.id, v_status, COALESCE(v_outcome, 'none')
                USING ERRCODE = 'check_violation';
        END IF;
    ELSIF v_status = 'INELIGIBLE' THEN
        IF v_outcome IS NOT NULL AND v_outcome <> 'INELIGIBLE' THEN
            RAISE EXCEPTION
                'application % is INELIGIBLE but the совет decided %', NEW.id, v_outcome
                USING ERRCODE = 'check_violation';
        END IF;
    END IF;
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER application_status_outcome_tg
    AFTER UPDATE ON application
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    WHEN (OLD.status IS DISTINCT FROM NEW.status
          OR OLD.eligibility_outcome IS DISTINCT FROM NEW.eligibility_outcome)
    EXECUTE FUNCTION enforce_status_agrees_with_outcome();


-- ---------------------------------------------------------------------------
-- 3. At commit, an ENROLLED application has its досие
-- ---------------------------------------------------------------------------
-- The other half of V34. One function, queued from both sides: when a status changes, and
-- when a досие is deleted — V34 left the direct DELETE unguarded because it had no actor to
-- check; this needs none, it only asks whether the two records agree once the transaction
-- is over. demo-reset.sql deletes the досие and moves the status in one transaction, which
-- is exactly what this permits. An application deleted outright takes its досие with it
-- (ON DELETE CASCADE) and is not found here.
CREATE OR REPLACE FUNCTION enforce_enrolled_has_dossier()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_application_id BIGINT;
    v_status         TEXT;
BEGIN
    IF TG_TABLE_NAME = 'doctoral_student' THEN
        v_application_id := OLD.application_id;
    ELSE
        v_application_id := NEW.id;
    END IF;

    SELECT status INTO v_status FROM application WHERE id = v_application_id;
    IF NOT FOUND OR v_status <> 'ENROLLED' THEN
        RETURN NULL;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM doctoral_student ds WHERE ds.application_id = v_application_id) THEN
        RAISE EXCEPTION
            'application % is ENROLLED but has no студентско досие: enrollment opens one (Art. 32), and removing it means undoing the enrollment',
            v_application_id
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER application_enrolled_dossier_tg
    AFTER UPDATE ON application
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    WHEN (OLD.status IS DISTINCT FROM NEW.status)
    EXECUTE FUNCTION enforce_enrolled_has_dossier();

CREATE CONSTRAINT TRIGGER doctoral_student_removal_tg
    AFTER DELETE ON doctoral_student
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION enforce_enrolled_has_dossier();
