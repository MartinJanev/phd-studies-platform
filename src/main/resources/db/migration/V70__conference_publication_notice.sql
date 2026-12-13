-- Art. 42(4): publish the conference date, venue and agenda at least notice_days_min
-- before the start. Moving the date after publication must respect the same notice.
CREATE FUNCTION enforce_conference_notice() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    days_required smallint;
BEGIN
    IF NEW.status IS NOT DISTINCT FROM OLD.status AND NEW.held_on IS NOT DISTINCT FROM OLD.held_on
       AND NEW.venue IS NOT DISTINCT FROM OLD.venue THEN
        RETURN NEW;
    END IF;
    IF OLD.status <> 'DRAFT' AND NEW.definition_id IS DISTINCT FROM OLD.definition_id THEN
        RAISE EXCEPTION 'cannot change the announced activity' USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.status = 'PUBLISHED' OR OLD.status = 'PUBLISHED' THEN
        SELECT notice_days_min INTO days_required FROM activity_definition
         WHERE id = NEW.definition_id AND kind = 'CONFERENCE';
        IF FOUND AND (NEW.held_on IS NULL OR NULLIF(btrim(NEW.venue), '') IS NULL
            OR ((OLD.status <> 'PUBLISHED' OR NEW.held_on IS DISTINCT FROM OLD.held_on)
                AND (days_required IS NULL OR NEW.held_on - now() < days_required * interval '24 hours'))) THEN
            RAISE EXCEPTION 'violates constraint "activity_event_notice_tg"'
                USING ERRCODE = 'check_violation', CONSTRAINT = 'activity_event_notice_tg';
        END IF;
    END IF;
    RETURN NEW;
END; $$;

CREATE TRIGGER activity_event_notice_tg
    BEFORE UPDATE OF status, held_on, venue, definition_id ON activity_event
    FOR EACH ROW EXECUTE FUNCTION enforce_conference_notice();
