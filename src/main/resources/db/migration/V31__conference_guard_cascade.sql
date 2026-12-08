-- V31__conference_guard_cascade.sql
--
-- V26 cites no article; the closest is Art. 45 (the mentor's yearly report), and how V26's
-- report relates to it is open question #14. This migration changes no rule — it only lets
-- V26's own rule survive a cascade.
--
-- guard_conference_report_editable() (V26) refuses any change to a conference unless its
-- report is editable, and treats "report not found" as "not editable". But
-- student_conference_participation is ON DELETE CASCADE from doctoral_annual_report, and
-- during that cascade the report row is already gone. So deleting any report that had a
-- conference failed — a DRAFT included (TX.17). Latent: nothing deletes reports yet.
--
-- Same reading as V29's prior_education guard: on DELETE, a missing parent means the parent
-- is being deleted, and deleting it is its own decision. INSERT and UPDATE still refuse a
-- missing report, as before. The trigger (conference_report_editable_guard) calls the
-- function by name and is not touched.

CREATE OR REPLACE FUNCTION guard_conference_report_editable()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_report_id BIGINT;
    v_status TEXT;
BEGIN
    IF TG_OP = 'DELETE' THEN
        v_report_id := OLD.annual_report_id;
    ELSE
        v_report_id := NEW.annual_report_id;
    END IF;
    SELECT status INTO v_status FROM doctoral_annual_report WHERE id = v_report_id;
    -- The only change from V26: a DELETE whose report is already gone is the cascade.
    IF TG_OP = 'DELETE' AND NOT FOUND THEN
        RETURN OLD;
    END IF;
    IF v_status IS NULL OR v_status NOT IN ('DRAFT', 'SUPERVISOR_REVISION', 'COORDINATOR_REVISION') THEN
        RAISE EXCEPTION 'conference activity can only be changed while its report is editable'
            USING ERRCODE = 'check_violation';
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;
