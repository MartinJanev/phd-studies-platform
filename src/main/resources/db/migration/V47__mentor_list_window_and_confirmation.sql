-- V47__mentor_list_window_and_confirmation.sql
--
-- RC.12. The list of mentors changes only when the Правилник lets it, and the Стручен совет
-- confirms it.
--
--   Art. 46(1)  the совет sets the list of mentors with free places BEFORE the конкурс is
--               published (V15 already requires one mentor per programme by then);
--   Art. 46(2)  it is supplemented with new mentors and freed places „во рамките на роковите
--               за пријавување“;
--   Art. 8      the Стручен совет „ја потврдува листата на слободни ментори“.
--
-- Until now MentorServiceImpl.accredit and withdrawAccreditation worked at any time, a mentor
-- a submitted application had proposed could be taken off the list under the candidate, and
-- nobody confirmed anything. Three guards:
--
-- 1. THE WINDOW (call_study_program_mentor_window_tg). Adding a mentor, or adding places,
--    is refused once the конкурс is published and its submission_deadline has passed. Cutting
--    places stays possible — V3 and the service refuse a cut below the places already taken.
--
-- 2. THE PROPOSING CANDIDATE (call_study_program_mentor_withdrawal_tg). A mentor cannot be
--    withdrawn while an application still in the procedure proposes them: anything but DRAFT
--    (not yet a candidature), WITHDRAWN and FINAL_REJECTED (out of it). INELIGIBLE still
--    blocks: the candidate may appeal (Art. 28) and come back.
--
-- 3. THE CONFIRMATION (call_study_program.mentor_list_confirmed_*). The board confirms each
--    programme's list; a конкурс is published only when every programme's list is confirmed
--    (call_mentor_list_confirmed_tg). A change to a DRAFT's list clears the confirmation —
--    the board confirmed a different list (call_study_program_mentor_confirmation_tg). The
--    supplements Art. 46(2) allows after publication do not ask for a new confirmation;
--    whether they should is open question #19.
--
-- app.admin_override = 'true' passes guards 1 and 2, as in V7, V29 and V43. A cascade from a
-- deleted programme passes guard 2 (V29, V31).

ALTER TABLE call_study_program
    ADD COLUMN mentor_list_confirmed_at TIMESTAMPTZ,
    ADD COLUMN mentor_list_confirmed_by VARCHAR(255),
    ADD CONSTRAINT csp_mentor_list_confirmed_ck CHECK (
        (mentor_list_confirmed_at IS NULL) = (mentor_list_confirmed_by IS NULL));

COMMENT ON COLUMN call_study_program.mentor_list_confirmed_at IS
    'Art. 8: when the Стручен совет confirmed this programme''s list of mentors';


-- 1. The window ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION enforce_mentor_list_window()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_status   VARCHAR(16);
    v_deadline TIMESTAMPTZ;
BEGIN
    IF TG_OP = 'UPDATE' AND NEW.slots <= OLD.slots THEN
        RETURN NEW;                       -- not an addition (V27: a re-save passes too)
    END IF;
    IF current_setting('app.admin_override', true) = 'true' THEN
        RETURN NEW;
    END IF;

    SELECT c.status, c.submission_deadline INTO v_status, v_deadline
      FROM call_study_program csp JOIN call c ON c.id = csp.call_id
     WHERE csp.id = NEW.call_study_program_id;

    IF v_status <> 'DRAFT' AND now() > v_deadline THEN
        RAISE EXCEPTION
            'чл. 46 ст. 2: листата на ментори се дополнува само во рокот за пријавување (истекол на %)',
            v_deadline
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER call_study_program_mentor_window_tg
    BEFORE INSERT OR UPDATE ON call_study_program_mentor
    FOR EACH ROW EXECUTE FUNCTION enforce_mentor_list_window();


-- 2. The proposing candidate ---------------------------------------------------------------
CREATE OR REPLACE FUNCTION enforce_mentor_withdrawal()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_pending INTEGER;
BEGIN
    IF current_setting('app.admin_override', true) = 'true' THEN
        RETURN OLD;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM call_study_program WHERE id = OLD.call_study_program_id) THEN
        RETURN OLD;                       -- ON DELETE CASCADE from the programme
    END IF;

    SELECT count(*) INTO v_pending
      FROM application a
     WHERE a.call_study_program_id = OLD.call_study_program_id
       AND a.proposed_mentor_id = OLD.mentor_id
       AND a.status NOT IN ('DRAFT', 'WITHDRAWN', 'FINAL_REJECTED');

    IF v_pending > 0 THEN
        RAISE EXCEPTION
            'чл. 46: менторот не може да се повлече од листата додека % кандидатура/и во постапка го предлагаат',
            v_pending
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN OLD;
END;
$$;

CREATE TRIGGER call_study_program_mentor_withdrawal_tg
    BEFORE DELETE ON call_study_program_mentor
    FOR EACH ROW EXECUTE FUNCTION enforce_mentor_withdrawal();


-- 3. The confirmation ----------------------------------------------------------------------
-- A change to a DRAFT's list undoes the board's confirmation of it.
CREATE OR REPLACE FUNCTION clear_mentor_list_confirmation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_csp BIGINT := COALESCE(NEW.call_study_program_id, OLD.call_study_program_id);
BEGIN
    IF TG_OP = 'UPDATE' AND NEW.slots IS NOT DISTINCT FROM OLD.slots THEN
        RETURN NULL;                      -- V27: a re-save changes no list
    END IF;

    UPDATE call_study_program csp
       SET mentor_list_confirmed_at = NULL, mentor_list_confirmed_by = NULL
      FROM call c
     WHERE csp.id = v_csp AND c.id = csp.call_id AND c.status = 'DRAFT'
       AND csp.mentor_list_confirmed_at IS NOT NULL;
    RETURN NULL;
END;
$$;

CREATE TRIGGER call_study_program_mentor_confirmation_tg
    AFTER INSERT OR UPDATE OR DELETE ON call_study_program_mentor
    FOR EACH ROW EXECUTE FUNCTION clear_mentor_list_confirmation();

-- Publication waits for every programme's confirmed list. Fires after V15's
-- call_lifecycle_tg (same event, name order), so V15's own refusals are reported first.
CREATE OR REPLACE FUNCTION enforce_mentor_list_confirmed()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_unconfirmed INTEGER;
BEGIN
    IF NOT (OLD.status = 'DRAFT' AND NEW.status = 'PUBLISHED') THEN
        RETURN NEW;
    END IF;

    SELECT count(*) INTO v_unconfirmed
      FROM call_study_program
     WHERE call_id = NEW.id AND mentor_list_confirmed_at IS NULL;

    IF v_unconfirmed > 0 THEN
        RAISE EXCEPTION
            'чл. 8: Стручниот совет не ја потврдил листата на ментори за % студиска/и програма/и',
            v_unconfirmed
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER call_mentor_list_confirmed_tg
    BEFORE UPDATE OF status ON call
    FOR EACH ROW EXECUTE FUNCTION enforce_mentor_list_confirmed();
