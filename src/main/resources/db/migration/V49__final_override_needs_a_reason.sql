-- V49__final_override_needs_a_reason.sql
--
-- RC.21. The administrator may correct a final decision, but never without a written reason.
--
-- Art. 28(3): the совет's decision on a приговор is конечна. Art. 29(3): the конечна листа is
-- конечна. V10 lets SYSTEM_ADMIN make any transition, deliberately — real systems need a way
-- to repair a mistake — and every move is audited. But nothing asked WHY: forceStatus wrote
-- "administrative override" for a blank note, so FINAL_REJECTED -> FINAL_ACCEPTED looked the
-- same in the audit trail as fixing a typo.
--
-- THE RULE. When SYSTEM_ADMIN moves an application out of a status the Правилник makes final —
-- FINAL_ACCEPTED, FINAL_REJECTED (Art. 29(3)) or ENROLLED (an executed договор, Art. 32) — the
-- audit note (app.transition_note, which V2 writes into application_status_change.note) must
-- carry a written reason of at least 10 characters. Every other role's legal move out of
-- these statuses is untouched: T17 enrollment, T18 withdrawal. So is FINAL_ACCEPTED ->
-- ENROLLED by anyone: that carries the decision out, it does not reopen it.
--
-- The reason is not judged, only required: whether a correction is lawful is for whoever
-- reads the audit trail. A trigger rather than an allowed_transition flag because V2's
-- requires_reason means a structured RejectionReason, and this is free text.

CREATE OR REPLACE FUNCTION enforce_final_override_reason()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.status IS NOT DISTINCT FROM OLD.status
       OR OLD.status NOT IN ('FINAL_ACCEPTED', 'FINAL_REJECTED', 'ENROLLED')
       OR (OLD.status = 'FINAL_ACCEPTED' AND NEW.status = 'ENROLLED')
       OR current_setting('app.actor_role', true) IS DISTINCT FROM 'SYSTEM_ADMIN' THEN
        RETURN NEW;
    END IF;

    IF length(btrim(coalesce(current_setting('app.transition_note', true), ''))) < 10 THEN
        RAISE EXCEPTION
            'чл. 28 ст. 3, чл. 29 ст. 3: % е конечна одлука — промената бара писмено образложение',
            OLD.status
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER application_final_override_reason_tg
    BEFORE UPDATE OF status ON application
    FOR EACH ROW EXECUTE FUNCTION enforce_final_override_reason();
