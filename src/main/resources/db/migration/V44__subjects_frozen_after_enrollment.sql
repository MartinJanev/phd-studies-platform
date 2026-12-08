-- V44__subjects_frozen_after_enrollment.sql
--
-- RC.13. After enrollment, a signed choice of subjects changes only on request.
--
-- Art. 37(2): the chosen subjects are entered in the student's records and индекс. Art.
-- 37(3)-(4): changing them takes a молба and a fee, and the совет decides. V24 froze a signed
-- row against moving or deleting it, but the mentor could withdraw the signature, and with it
-- the freeze, at any time — after ENROLLED too. Withdraw, remove, add, sign again: a swap
-- with no request and no decision.
--
-- THE RULE. Once the application is ENROLLED, a signature on a chosen subject cannot be
-- withdrawn. Every change to a signed subject went through that withdrawal (V24 refuses the
-- rest), so this one refusal closes the door. Completing a selection that was never signed is
-- not a change and stays possible.
--
-- What is NOT built yet: the молба itself — a request recorded by the student or mentor,
-- decided by SP_COUNCIL, that lifts this freeze for the subjects it names (TASKS RC.13b).
-- Until then the documented hatch, app.admin_override = 'true', is the way to carry out a
-- change the совет has decided on paper.

CREATE OR REPLACE FUNCTION enforce_no_unsign_after_enrollment()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    -- Only a withdrawal: signed before, unsigned now. (V27: every other save passes.)
    IF OLD.signed_at IS NULL OR NEW.signed_at IS NOT NULL THEN
        RETURN NEW;
    END IF;
    IF current_setting('app.admin_override', true) = 'true' THEN
        RETURN NEW;
    END IF;

    IF EXISTS (SELECT 1 FROM application a WHERE a.id = NEW.application_id AND a.status = 'ENROLLED') THEN
        RAISE EXCEPTION
            'чл. 37 ст. 3-4: по запишувањето избраните предмети се менуваат само по молба и одлука на советот'
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER sce_unsign_after_enrollment_tg
    BEFORE UPDATE OF signed_at, signed_by ON student_course_enrolment
    FOR EACH ROW EXECUTE FUNCTION enforce_no_unsign_after_enrollment();
