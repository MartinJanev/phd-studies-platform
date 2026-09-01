-- V17__enrollment_window.sql
--
-- Рок за запишување, enforced by the database (invariant 4: deadlines are hard).
--
-- THE GAP THIS CLOSES. V1 gave `call` five deadlines and ordered them
-- (call_deadline_order_ck). Four of the five now bind something: submission is guarded by
-- enforce_submission_window (V1) and the appeal window by appeal_window_tg (V16);
-- preliminary_list_date and final_list_date describe publication dates rather than gate an
-- action. enrollment_deadline bound nothing at all — an application could reach ENROLLED
-- an arbitrary number of years after the конкурс closed. Slice 5 built the whole enrollment
-- path (contract, three signatures, досие) on top of that column without ever reading it.
--
-- THE CITATION, and why it is not Art. 32. Art. 32 is the natural-looking reference and it
-- is the wrong one: it says only that "при запишувањето, студентите потпишуваат договор за
-- студирање" and names who signs. It carries no рок. The authority is Art. 30:
--
--     "Роковите за пријавување на кандидатите, за објавување на листите, за одлучување по
--      приговори и за ДРУГИТЕ ЕЛЕМЕНТИ ПОВРЗАНИ СО ПОСТАПКАТА ЗА ЗАПИШУВАЊЕ, се
--      утврдуваат со Конкурсот."
--
-- Enrollment itself is the last of those "други елементи поврзани со постапката за
-- запишување", so its рок lives on the Конкурс like every other. The professor's
-- specification is more direct and lists the five рокови one by one under Управување со
-- конкурс — "рокови за пријавување; рокови за објава на прелиминарни листи; рокови за
-- приговор; рокови за конечна листа; РОКОВИ ЗА ЗАПИШУВАЊЕ" — mapping one-to-one onto V1's
-- five columns, and makes "дали се почитувани роковите" an explicit validation requirement.
-- So the рок is the Правилник's (Art. 30), and the requirement to enforce it is the spec's.
--
-- WHY ON THE TRANSITION AND NOT ON A ROW INSERT. V16 hung the appeal window on the INSERT
-- into `appeal`, because filing the приговор is the act being timed. Here the act being
-- timed is запишување itself, which is precisely the FINAL_ACCEPTED -> ENROLLED move; there
-- is no later row whose creation marks it (doctoral_student is written after, and V6 already
-- refuses it before ENROLLED). So the transition is the only correct place.
--
-- This binds SYSTEM_ADMIN too, and that is deliberate. V10's god mode is over TRANSITIONS
-- ONLY — its own header says the regulatory guards "mentor capacity (V3), the submission
-- window and code immutability (V1), document completeness (V5) ..." still apply to it,
-- "because those encode the Правилник itself". A рок утврден со Конкурсот is one of those.
-- Nothing here reads app.admin_override; a genuinely late enrollment is a change to the
-- конкурс's рок, which is a конкурс edit, not a status override.
--
-- Only the upper bound is enforced, for the same reason V16 gives: a lower bound is already
-- implied by the status, since an application cannot be FINAL_ACCEPTED before the конечна
-- листа exists, and neither document states one.
--
-- Trigger naming: PostgreSQL fires BEFORE triggers in name order, so this runs after V6's
-- application_zenroll_contract_tg ("c" < "w"). Either order is correct — both only ever
-- raise — but the signature message is the more actionable of the two, so it going first is
-- the friendlier accident.


CREATE OR REPLACE FUNCTION enforce_enrollment_window()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_deadline TIMESTAMPTZ;
BEGIN
    IF TG_OP = 'UPDATE' AND NEW.status IS NOT DISTINCT FROM OLD.status THEN
        RETURN NEW;
    END IF;
    IF NEW.status <> 'ENROLLED' THEN
        RETURN NEW;
    END IF;

    SELECT c.enrollment_deadline
      INTO v_deadline
      FROM call_study_program csp
      JOIN call c ON c.id = csp.call_id
     WHERE csp.id = NEW.call_study_program_id;

    IF now() > v_deadline THEN
        RAISE EXCEPTION
            'Art. 30: enrollment at % is past the конкурс enrollment deadline %',
            now(), v_deadline
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER application_zenroll_window_tg
    BEFORE UPDATE OF status ON application
    FOR EACH ROW EXECUTE FUNCTION enforce_enrollment_window();

COMMENT ON COLUMN call.enrollment_deadline IS 'Рок за запишување (Art. 30; spec §Управување со конкурс) — the deadline for reaching ENROLLED. Enforced by application_zenroll_window_tg (V17).';
