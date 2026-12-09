-- V53__appeal_decision_deadline_frozen.sql
--
-- TX.20 on top of RC.9 (V46). Two branches added call.appeal_decision_deadline for Art. 30's
-- рок „за одлучување по приговори“ independently; V46's column and order check are the ones
-- kept. What the other (cross-cutting-tasks' former V41) also did, and this migration adds:
--
--   V33 freezes the рокови of a конкурс once it leaves DRAFT — they are part of the public act
--   (Art. 20(5)), and candidates order their affairs by them. The sixth рок is one of them, so
--   it is frozen with the other five.
--
-- Enforcement stays soft as V46 decided: the database orders and freezes the рок, but never
-- refuses a late decision; the совет's /appeals inbox flags overdue приговори.

CREATE OR REPLACE FUNCTION enforce_call_deadlines_draft_only()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF OLD.status = 'DRAFT' THEN
        RETURN NEW;
    END IF;

    IF NEW.submission_deadline      IS DISTINCT FROM OLD.submission_deadline
    OR NEW.preliminary_list_date    IS DISTINCT FROM OLD.preliminary_list_date
    OR NEW.appeal_deadline          IS DISTINCT FROM OLD.appeal_deadline
    OR NEW.appeal_decision_deadline IS DISTINCT FROM OLD.appeal_decision_deadline
    OR NEW.final_list_date          IS DISTINCT FROM OLD.final_list_date
    OR NEW.enrollment_deadline      IS DISTINCT FROM OLD.enrollment_deadline THEN
        RAISE EXCEPTION
            'Art. 20(5)/30: the рокови of a конкурс cannot be changed once it has been published (status %)',
            OLD.status
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$;
