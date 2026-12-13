-- Art. 42 (A42.2b): one live submission per student and obligation, across events.
-- Keep the event's definition on the submission so an index can enforce the rule when
-- concurrent transactions submit to different events. The composite FK keeps it tied to
-- the event, including when a draft event is moved to a different definition.
ALTER TABLE activity_submission ADD COLUMN definition_id BIGINT;

UPDATE activity_submission s
   SET definition_id = e.definition_id
  FROM activity_event e
 WHERE e.id = s.event_id;

ALTER TABLE activity_event
    ADD CONSTRAINT activity_event_id_definition_uq UNIQUE (id, definition_id);

ALTER TABLE activity_submission
    ALTER COLUMN definition_id SET NOT NULL,
    DROP CONSTRAINT activity_submission_event_fk,
    ADD CONSTRAINT activity_submission_event_fk FOREIGN KEY (event_id, definition_id)
        REFERENCES activity_event (id, definition_id) ON UPDATE CASCADE;

-- If V61 admitted concurrent duplicates, index creation reports the conflicting key and
-- Flyway rolls back the migration. Keep both submissions and their histories for review.
CREATE UNIQUE INDEX activity_submission_one_obligation_uq
    ON activity_submission (doctoral_student_id, definition_id)
    WHERE status NOT IN ('DRAFT', 'WITHDRAWN', 'NOT_PASSED');

CREATE FUNCTION derive_activity_submission_definition() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    SELECT e.definition_id INTO NEW.definition_id
      FROM activity_event e
     WHERE e.id = NEW.event_id;
    RETURN NEW;
END; $$;

CREATE TRIGGER activity_submission_definition_tg
    BEFORE INSERT ON activity_submission
    FOR EACH ROW WHEN (NEW.definition_id IS NULL)
    EXECUTE FUNCTION derive_activity_submission_definition();

-- V61's content checks still apply when submitting. The index now owns uniqueness.
CREATE OR REPLACE FUNCTION enforce_activity_submission_content() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_min_pages  SMALLINT;
    v_prereq_def BIGINT;
BEGIN
    IF NEW.status <> 'SUBMITTED' OR OLD.status = 'SUBMITTED' THEN
        RETURN NEW;
    END IF;

    SELECT d.min_pages, d.prerequisite_definition_id INTO v_min_pages, v_prereq_def
      FROM activity_definition d
     WHERE d.id = NEW.definition_id;

    IF v_min_pages IS NOT NULL AND (NEW.page_count IS NULL OR NEW.page_count <= v_min_pages) THEN
        RAISE EXCEPTION 'чл. 42 ст. 2: трудот е во обем над % страници', v_min_pages
            USING ERRCODE = 'check_violation';
    END IF;

    IF v_prereq_def IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM activity_submission p
         WHERE p.id = NEW.prerequisite_submission_id
           AND p.doctoral_student_id = NEW.doctoral_student_id
           AND p.definition_id = v_prereq_def
           AND p.status IN ('REVIEWED', 'PASSED')) THEN
        RAISE EXCEPTION 'чл. 42 ст. 4: се презентира рецензираниот труд од претходниот семинар на истиот студент'
            USING ERRCODE = 'check_violation';
    END IF;
    IF v_prereq_def IS NULL AND NEW.prerequisite_submission_id IS NOT NULL THEN
        RAISE EXCEPTION 'this activity has no prerequisite' USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END; $$;
