-- V16__appeal_window.sql
--
-- Рок за приговор, enforced by the database (invariant 4: deadlines are hard).
--
-- THE GAP THIS CLOSES. V1 gave `call` five deadlines and ordered them
-- (call_deadline_order_ck), and docs/notes/transition-map.md lists "appeal window" as the
-- condition on edges T11/T12 — but nothing ever enforced it. The only deadline trigger in
-- the schema was enforce_submission_window (V1), which covers submissions alone. TASKS.md
-- meanwhile claimed the database already rejected a late приговор; it did not. Corrected in
-- the same change as this migration.
--
-- The requirement is explicit in the professor's specification (§Приговори):
--
--     "Системот мора да овозможи кандидатот да поднесе приговор на прелиминарната листа
--      ВО РОК УТВРДЕН СО КОНКУРСОТ."
--
-- and Art. 30 of the Правилник puts the рокови on the Конкурс:
--
--     "Роковите за пријавување на кандидатите, за објавување на листите, за одлучување по
--      приговори и за другите елементи поврзани со постапката за запишување, се утврдуваат
--      со Конкурсот."
--
-- The spec lists exactly five рокови and they map one-to-one onto V1's five columns, so
-- call.appeal_deadline is the FILING deadline. No sixth column is missing.
--
-- WHY ON THE INSERT AND NOT ON THE STATUS TRANSITION. The transition map hangs the window
-- on T11/T12, which makes the status move look like the natural place. V8's header settles
-- it the other way: "Filing the приговор is the act of appealing; the application reaches
-- APPEAL_SUBMITTED via the V2 guard first, then the record is created." The service does
-- both in one transaction, so a refusal here rolls the status change back with it. Guarding
-- the transition as well would only cover the admin force-status path (V10), which is
-- deliberately unrestricted and separately audited.
--
-- Only the upper bound is enforced. A lower bound ("not before the прелиминарна листа is
-- published") is already implied by the status — an application cannot be
-- PRELIMINARY_REJECTED before the list exists — and neither document states one, so
-- inventing it would answer a question nobody asked.
--
-- This is a NEW trigger rather than a replacement of V8's enforce_appeal_when_appealing, so
-- that V8 keeps saying what it does. PostgreSQL fires BEFORE INSERT triggers in name order;
-- either order is correct here, since both only ever raise.


CREATE OR REPLACE FUNCTION enforce_appeal_window()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_deadline TIMESTAMPTZ;
BEGIN
    SELECT c.appeal_deadline
      INTO v_deadline
      FROM application a
      JOIN call_study_program csp ON csp.id = a.call_study_program_id
      JOIN call c ON c.id = csp.call_id
     WHERE a.id = NEW.application_id;

    IF NEW.submitted_at > v_deadline THEN
        RAISE EXCEPTION
            'Art. 28/30: приговор at % is past the конкурс appeal deadline %',
            NEW.submitted_at, v_deadline
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER appeal_window_tg
    BEFORE INSERT ON appeal
    FOR EACH ROW EXECUTE FUNCTION enforce_appeal_window();

COMMENT ON COLUMN call.appeal_deadline IS 'Рок за приговор (Art. 30; spec §Приговори) — the deadline for FILING. Enforced by appeal_window_tg (V16).';
