-- V34__enrollment_reversal_guard.sql
--
-- TX.8. A студентско досие could outlive its enrollment.
--
-- WHAT WAS WRONG. V6's guard 3 (doctoral_student_for_enrolled_tg) checks that the
-- application is ENROLLED at the moment the досие is INSERTed, and nothing looked again
-- afterwards. SYSTEM_ADMIN may make any transition (V10), so forcing an application
-- ENROLLED -> FINAL_ACCEPTED went through, fully audited, and left this behind:
--
--     application 5 | FINAL_ACCEPTED |  doctoral_student 123456789101
--
-- a матичен број belonging to an application that is not enrolled. Found by clicking,
-- 2026-09-01.
--
-- THE RULE. An application cannot leave ENROLLED while it has a досие. This is reading A of
-- open-regulatory-questions.md #5, chosen on 2026-12-07: enrollment is undone explicitly —
-- the досие is removed first, deliberately, and only then may the status move. The two
-- records can no longer disagree in this direction, because the move that made them
-- disagree is refused.
--
-- WHY NOT THE OTHER TWO READINGS.
--   B (remove the досие with the transition, by cascade) would make a destructive act a
--     side effect: a status dropdown would silently destroy a матичен број.
--   C (keep the досие, mark it inactive) answers a different question. A student who
--     really enrolled and later leaves has NOT been un-enrolled — their application stays
--     ENROLLED for good, and what changes is their status as a student, on the досие:
--     мирување (Art. 77-78), прекин (Art. 79), престанок (Art. 86). That lifecycle is not
--     built yet and is not this migration's. This one is only about an enrollment that
--     should never have happened.
--
-- WHO MAY UNDO AN ENROLLMENT. Nobody at this level — the database only refuses the
-- inconsistent state. The one code path that removes a досие is
-- AdminService.undoEnrollment, reachable by SYSTEM_ADMIN alone: it deletes the досие and
-- moves the application back to FINAL_ACCEPTED in one transaction, and writes the removed
-- матичен број and the stated reason into the audit note of that transition, so the number
-- stays recoverable from application_status_change after the row is gone.
--
-- There is deliberately no app.admin_override hatch. The explicit undo is the override.
--
-- IT COMPARES VALUES rather than firing on `UPDATE OF status`: Hibernate names every column
-- in every UPDATE, so a column-scoped trigger fires on writes that do not move the status
-- (the V27 lesson). The early return makes those free.
--
-- NOT COVERED, on purpose.
--   * The reverse: an ENROLLED application WITHOUT a досие. That state is reachable today —
--     the override can force a status to ENROLLED without opening one — and is part of
--     TX.10, the wider "status drifts from the records beside it" family.
--   * A direct `DELETE FROM doctoral_student` in psql. demo-reset.sql does exactly that, on
--     purpose. Guarding it would need the actor settings on a DELETE, which nothing sets.

CREATE OR REPLACE FUNCTION enforce_enrollment_reversal()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_matriculation TEXT;
BEGIN
    IF OLD.status <> 'ENROLLED' OR NEW.status = 'ENROLLED' THEN
        RETURN NEW;
    END IF;

    SELECT ds.matriculation_number INTO v_matriculation
      FROM doctoral_student ds
     WHERE ds.application_id = OLD.id;

    IF FOUND THEN
        RAISE EXCEPTION
            'application % is enrolled and has a студентско досие (матичен број %): undo the enrollment explicitly before moving it to %',
            OLD.id, v_matriculation, NEW.status
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER application_enrollment_reversal_tg
    BEFORE UPDATE ON application
    FOR EACH ROW EXECUTE FUNCTION enforce_enrollment_reversal();
