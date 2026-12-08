-- V43__mentor_consent_frozen.sql
--
-- RC.10. A mentor's consent cannot be taken back after it has had legal effect.
--
-- Art. 31: the mentor „потпишува“ an initial consent when the candidate applies and a final
-- consent after admission. V3 checks each at the transition it gates — INITIAL when the
-- candidate becomes PRELIMINARY_ACCEPTED, FINAL when they become ENROLLED — and nothing looked
-- again: MentorServiceImpl.recordConsent overwrote the row at any time, so a granted consent
-- could turn into a refusal under a candidate already admitted or enrolled. The status then
-- stood on a consent that no longer existed (the same drift TX.10 closes for other records).
--
-- THE RULE. The consent row's substance (granted, mentor, stage, application) is frozen, and
-- the row cannot be deleted:
--   INITIAL  once the application is PRELIMINARY_ACCEPTED, FINAL_ACCEPTED or ENROLLED —
--            V3's occupying statuses, the ones admitted on the strength of it;
--   FINAL    once the application is ENROLLED.
-- `note` and `document_ref` stay editable: attaching the signed consent afterwards is
-- recording it, not changing it. Whether the signed document must be attached at all is open
-- question #18.
--
-- Changes that touch nothing frozen pass (V27: Hibernate re-saves every column). A cascade
-- from a deleted application passes (V29, V31: the parent row is already gone).
-- app.admin_override = 'true' is the one manual hatch, as in V7 and V29; demo-reset uses it.

CREATE OR REPLACE FUNCTION enforce_mentor_consent_frozen()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_status VARCHAR(32);
BEGIN
    IF current_setting('app.admin_override', true) = 'true' THEN
        RETURN COALESCE(NEW, OLD);
    END IF;

    IF TG_OP = 'UPDATE'
       AND NEW.granted        IS NOT DISTINCT FROM OLD.granted
       AND NEW.mentor_id      IS NOT DISTINCT FROM OLD.mentor_id
       AND NEW.stage          IS NOT DISTINCT FROM OLD.stage
       AND NEW.application_id IS NOT DISTINCT FROM OLD.application_id THEN
        RETURN NEW;
    END IF;

    SELECT a.status INTO v_status FROM application a WHERE a.id = OLD.application_id;
    IF NOT FOUND THEN
        RETURN COALESCE(NEW, OLD);   -- ON DELETE CASCADE from the application
    END IF;

    IF (OLD.stage = 'INITIAL' AND v_status IN ('PRELIMINARY_ACCEPTED', 'FINAL_ACCEPTED', 'ENROLLED'))
       OR (OLD.stage = 'FINAL' AND v_status = 'ENROLLED') THEN
        RAISE EXCEPTION
            'чл. 31: согласноста % на менторот веќе има правно дејство (кандидатурата е %) и не може да се менува',
            OLD.stage, v_status
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN COALESCE(NEW, OLD);
END;
$$;

CREATE TRIGGER mentor_consent_frozen_tg
    BEFORE UPDATE OR DELETE ON mentor_consent
    FOR EACH ROW EXECUTE FUNCTION enforce_mentor_consent_frozen();
