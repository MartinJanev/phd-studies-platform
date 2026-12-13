-- V61__activity_submission_guard.sql
--
-- A42.2b. What a submission must contain when it is submitted (→ SUBMITTED). V60 already
-- holds it to the event's window and requires a reason where the edge does.
--
--   Art. 42(2)  a seminar paper „во обем над 5 страници“ (СЕМ-1) / „над 10 страници“ (СЕМ-2):
--               page_count must EXCEED activity_definition.min_pages.
--   Art. 42(4)  КОНФ-2 / КОНФ-3: „презентација на рецензираниот труд од семинарот во
--               претходниот семестар“. Decision points D6 and D11 (docs/sources/
--               seminars-conferences.md l.320, l.470): without a reviewed seminar paper, the
--               review is completed first. So the submission names the student's OWN
--               submission to the prerequisite seminar, and that one is REVIEWED or PASSED.
--   One obligation is done once: a student has at most one live submission per obligation
--               (definition), across its events. A NOT_PASSED or WITHDRAWN one does not count,
--               so a retake at a later event is possible (A42.5d, open question #11).
--
-- Not here: the semester check (A42.0d, open question #13), and the documents (V62).

CREATE FUNCTION enforce_activity_submission_content() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_definition BIGINT;
    v_min_pages  SMALLINT;
    v_prereq_def BIGINT;
BEGIN
    IF NEW.status <> 'SUBMITTED' OR OLD.status = 'SUBMITTED' THEN
        RETURN NEW;
    END IF;

    SELECT d.id, d.min_pages, d.prerequisite_definition_id INTO v_definition, v_min_pages, v_prereq_def
      FROM activity_event e JOIN activity_definition d ON d.id = e.definition_id
     WHERE e.id = NEW.event_id;

    IF v_min_pages IS NOT NULL AND (NEW.page_count IS NULL OR NEW.page_count <= v_min_pages) THEN
        RAISE EXCEPTION 'чл. 42 ст. 2: трудот е во обем над % страници', v_min_pages
            USING ERRCODE = 'check_violation';
    END IF;

    IF v_prereq_def IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM activity_submission p JOIN activity_event pe ON pe.id = p.event_id
         WHERE p.id = NEW.prerequisite_submission_id
           AND p.doctoral_student_id = NEW.doctoral_student_id
           AND pe.definition_id = v_prereq_def
           AND p.status IN ('REVIEWED', 'PASSED')) THEN
        RAISE EXCEPTION 'чл. 42 ст. 4: се презентира рецензираниот труд од претходниот семинар на истиот студент'
            USING ERRCODE = 'check_violation';
    END IF;
    IF v_prereq_def IS NULL AND NEW.prerequisite_submission_id IS NOT NULL THEN
        RAISE EXCEPTION 'this activity has no prerequisite' USING ERRCODE = 'check_violation';
    END IF;

    IF EXISTS (
        SELECT 1 FROM activity_submission o JOIN activity_event oe ON oe.id = o.event_id
         WHERE o.doctoral_student_id = NEW.doctoral_student_id
           AND oe.definition_id = v_definition
           AND o.id <> NEW.id
           AND o.status NOT IN ('DRAFT', 'WITHDRAWN', 'NOT_PASSED')) THEN
        RAISE EXCEPTION 'one live submission per student and obligation'
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END; $$;

CREATE TRIGGER activity_submission_content_tg
    BEFORE UPDATE ON activity_submission
    FOR EACH ROW EXECUTE FUNCTION enforce_activity_submission_content();
