-- V29__prior_education_guard.sql
--
-- Art. 21: U1 sums the ECTS and U2 takes the просек of each prior study — the rows of
-- prior_education. Once an application leaves DRAFT those rows are the basis of the
-- council's decision (Art. 23(1)), so editing one afterwards rewrites the basis of a legal
-- act. Until now the DRAFT-only rule lived solely in
-- CandidateApplicationServiceImpl.requireDraft; the table had only a touch trigger (TX.12).
--
-- SCOPE — UPDATE and DELETE only, not INSERT. The real risk is rewriting or removing what was
-- submitted. Fixtures (the dev seeder, the service tests) insert rows for applications that
-- are already past DRAFT, and an INSERT cannot change what a decision was based on.
--
-- An UPDATE is checked against the application the row belongs to before AND after it, so a
-- row cannot be moved between applications to get round the rule.
--
-- Two ways through, both deliberate:
--   * app.admin_override = 'true' — the explicit manual hatch V7 introduced for published
--     lists. No application code sets it; it exists for a correction done by hand.
--   * the parent row is gone — prior_education is ON DELETE CASCADE from application, and
--     during that cascade the application is already deleted. Deleting the application is
--     its own decision (the admin tool); its prior studies go with it.

CREATE FUNCTION guard_prior_education_draft_only()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    v_override BOOLEAN := COALESCE(current_setting('app.admin_override', true) = 'true', FALSE);
    v_status   TEXT;
BEGIN
    IF v_override THEN
        RETURN COALESCE(NEW, OLD);
    END IF;

    SELECT status INTO v_status FROM application WHERE id = OLD.application_id;
    IF FOUND AND v_status <> 'DRAFT' THEN
        RAISE EXCEPTION
            'prior education of application % is frozen: it is % and no longer DRAFT (Art. 21, 23)',
            OLD.application_id, v_status
            USING ERRCODE = 'check_violation';
    END IF;

    IF TG_OP = 'UPDATE' AND NEW.application_id IS DISTINCT FROM OLD.application_id THEN
        SELECT status INTO v_status FROM application WHERE id = NEW.application_id;
        IF FOUND AND v_status <> 'DRAFT' THEN
            RAISE EXCEPTION
                'prior education cannot be moved onto application %: it is % and no longer DRAFT (Art. 21, 23)',
                NEW.application_id, v_status
                USING ERRCODE = 'check_violation';
        END IF;
    END IF;

    RETURN COALESCE(NEW, OLD);
END $$;

CREATE TRIGGER prior_education_guard_tg
    BEFORE UPDATE OR DELETE ON prior_education
    FOR EACH ROW EXECUTE FUNCTION guard_prior_education_draft_only();
