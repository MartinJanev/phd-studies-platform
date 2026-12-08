-- V42__dean_actor.sql
--
-- RC.2. The dean's signature on the договор за студирање is the dean's.
--
-- Art. 32(2): the договор is signed by the раководител на студиската програма, the
-- декан/директор and the student. V6 records three signatures and V6's guard admits ENROLLED
-- only with all three, but no DEAN actor existed: SignatoryRole.forActor let the служба
-- (ADMIN_OFFICE) and the administrator affix the DEAN signature. The records then showed a
-- dean's signature the dean never gave, and enrollment accepted it as one.
--
-- WHAT THIS ADDS
--   1. The role, as V11 added MENTOR: a row in actor_role, so an app_user can hold it. Like
--      the mentor, the dean drives no status transition — signing is not one — so there are
--      no allowed_transition rows.
--   2. A guard on study_contract_signature: a DEAN row must be signed by an account whose
--      role is DEAN. The service maps only DEAN to that signature now; this makes it hold for
--      every writer, psql included. SYSTEM_ADMIN is not exempt, deliberately: an
--      administrator's click is exactly the defect this closes.
--
-- Existing DEAN rows are not touched (the guard fires on new writes, and V18 freezes the
-- signatures of an enrolled student anyway).

INSERT INTO actor_role (code, description) VALUES
    ('DEAN', 'Декан/директор — signs the договор за студирање (Art. 32(2)); no status transition');

CREATE OR REPLACE FUNCTION enforce_dean_signs_as_dean()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.signatory_role <> 'DEAN' THEN
        RETURN NEW;
    END IF;

    -- V27: an UPDATE that did not change who signed is not a new signature.
    IF TG_OP = 'UPDATE'
       AND NEW.signed_by IS NOT DISTINCT FROM OLD.signed_by
       AND NEW.signatory_role IS NOT DISTINCT FROM OLD.signatory_role THEN
        RETURN NEW;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM app_user u
                    WHERE lower(u.username) = lower(NEW.signed_by)
                      AND u.role = 'DEAN') THEN
        RAISE EXCEPTION
            'чл. 32 ст. 2: договорот го потпишува деканот — % не е деканска сметка',
            NEW.signed_by
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER study_contract_signature_dean_tg
    BEFORE INSERT OR UPDATE ON study_contract_signature
    FOR EACH ROW EXECUTE FUNCTION enforce_dean_signs_as_dean();
