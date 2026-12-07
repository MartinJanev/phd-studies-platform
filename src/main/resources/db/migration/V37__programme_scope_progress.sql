-- V37__programme_scope_progress.sql
--
-- Extends V36's programme scope to the two status machines that came after admission
-- (TX.22): the годишен извештај (V26) and the status of the doctoral student (V35 —
-- Art. 76–79, 86).
--
-- V36 bound a координатор to the study programmes assigned to the account — the spec's
-- "Координатор на студиска програма" — and guarded the two places a координатор acted on
-- an application: its status and the Art. 32(2) signature. A report and a student belong to
-- a programme just as much, through the application the student enrolled on, and both have
-- a status guard that already receives the acting role and user. This adds the same
-- question beside each: may THIS person act on THIS programme?
--
-- Nothing new is decided here. Which roles are bound is still actor_role.programme_scoped,
-- who holds what is still app_user_study_program, and the answer is still V36's
-- actor_may_act_on_programme — including its exemption for the role-switching account.
--
-- NOT GUARDED HERE, because the row carries no acting role: opening a мирување period
-- (doctoral_student_hold) and granting an extension (doctoral_student_deadline_extension).
-- A hold is followed in the same transaction by the status change this does guard; an
-- extension is refused by StudentStatusService alone.


-- ---------------------------------------------------------------------------
-- The годишен извештај: reviewed by the programme's own координатор
-- ---------------------------------------------------------------------------
-- Reads app.report_actor_role / app.report_actor_user, the settings V26's guard uses.
CREATE OR REPLACE FUNCTION enforce_programme_scope_on_report()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_role    TEXT := current_setting('app.report_actor_role', true);
    v_user    TEXT := current_setting('app.report_actor_user', true);
    v_program BIGINT;
BEGIN
    IF NEW.status IS NOT DISTINCT FROM OLD.status THEN
        RETURN NEW;
    END IF;
    -- No actor: V26's guard refuses that and says why.
    IF v_role IS NULL OR v_role = '' OR v_user IS NULL OR v_user = '' THEN
        RETURN NEW;
    END IF;

    SELECT csp.study_program_id INTO v_program
      FROM doctoral_student ds
      JOIN application a          ON a.id = ds.application_id
      JOIN call_study_program csp ON csp.id = a.call_study_program_id
     WHERE ds.id = NEW.doctoral_student_id;

    IF NOT actor_may_act_on_programme(v_role, v_user, v_program) THEN
        RAISE EXCEPTION
            '% (%) is not assigned to the study programme of annual report % and may not review it',
            v_user, v_role, NEW.id
            USING ERRCODE = 'insufficient_privilege';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER doctoral_annual_report_programme_scope_tg
    BEFORE UPDATE OF status ON doctoral_annual_report
    FOR EACH ROW EXECUTE FUNCTION enforce_programme_scope_on_report();


-- ---------------------------------------------------------------------------
-- The student's status (Art. 76–79, 86): changed by the programme's own координатор
-- ---------------------------------------------------------------------------
-- Reads app.actor_role / app.actor_user, the settings V35's guard uses.
CREATE OR REPLACE FUNCTION enforce_programme_scope_on_student_status()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_role    TEXT := current_setting('app.actor_role', true);
    v_user    TEXT := current_setting('app.actor_user', true);
    v_program BIGINT;
BEGIN
    IF NEW.academic_status IS NOT DISTINCT FROM OLD.academic_status THEN
        RETURN NEW;
    END IF;
    -- No actor: V35's guard refuses that and says why.
    IF v_role IS NULL OR v_role = '' OR v_user IS NULL OR v_user = '' THEN
        RETURN NEW;
    END IF;

    SELECT csp.study_program_id INTO v_program
      FROM application a
      JOIN call_study_program csp ON csp.id = a.call_study_program_id
     WHERE a.id = NEW.application_id;

    IF NOT actor_may_act_on_programme(v_role, v_user, v_program) THEN
        RAISE EXCEPTION
            '% (%) is not assigned to the study programme of student % and may not change their status',
            v_user, v_role, NEW.id
            USING ERRCODE = 'insufficient_privilege';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER doctoral_student_programme_scope_tg
    BEFORE UPDATE ON doctoral_student
    FOR EACH ROW EXECUTE FUNCTION enforce_programme_scope_on_student_status();
