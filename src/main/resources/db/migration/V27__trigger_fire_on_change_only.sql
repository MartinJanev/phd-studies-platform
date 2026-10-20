-- V27__trigger_fire_on_change_only.sql
--
-- Two column-scoped triggers re-checked a rule on every UPDATE of the row, not only when
-- the columns they guard actually changed.
--
-- WHY THAT HAPPENED. PostgreSQL fires `UPDATE OF col` whenever `col` is *named* in the
-- statement's SET list, whatever its value. Hibernate names every updatable column in every
-- UPDATE (no entity here uses @DynamicUpdate). So a status change on `application` "touched"
-- submitted_at, and signing a subject "touched" course_id and semester.
--
-- WHAT IT BROKE.
--   1. enforce_submission_window (V1) — Art. 20(1)/(2), Art. 30. Once a конкурс left ACTIVE,
--      *every* later status change on its applications was refused as a late submission:
--      administrative and academic review, both lists, appeals and enrollment all run after
--      the конкурс is CLOSED, so the whole procedure froze there.
--   2. sce_course_offered_in_semester (V24) — elaborate, Табела 6.2.2/6.2.3. A course
--      deactivated after a candidate picked it made that row impossible to sign or unsign,
--      and V24 forbids deleting a signed row, so it was stuck for good.
--
-- THE FIX. Each function returns early on UPDATE when its guarded columns are unchanged.
-- The rules themselves are unchanged: submitting, re-dating a submission or moving it to
-- another programme is still checked against the window, and picking or moving to an
-- inactive / wrongly-semestered course is still refused. Done in the database, not with
-- @DynamicUpdate, so it holds for psql and every future entity alike.
--
-- Every other `UPDATE OF` trigger (V2, V3, V5, V6, V15, V17, V25, V26) already early-returns
-- on an unchanged value or is correct to re-check; they are deliberately not touched.


CREATE OR REPLACE FUNCTION enforce_submission_window()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_deadline   TIMESTAMPTZ;
    v_call_status VARCHAR(16);
BEGIN
    IF NEW.submitted_at IS NULL THEN
        RETURN NEW;
    END IF;

    -- V27: an UPDATE that did not move the submission is not a submission.
    IF TG_OP = 'UPDATE'
       AND NEW.submitted_at IS NOT DISTINCT FROM OLD.submitted_at
       AND NEW.call_study_program_id IS NOT DISTINCT FROM OLD.call_study_program_id THEN
        RETURN NEW;
    END IF;

    SELECT c.submission_deadline, c.status
      INTO v_deadline, v_call_status
      FROM call_study_program csp
      JOIN call c ON c.id = csp.call_id
     WHERE csp.id = NEW.call_study_program_id;

    IF NEW.submitted_at > v_deadline THEN
        RAISE EXCEPTION
            'Art. 30: submission at % is past the конкурс deadline %',
            NEW.submitted_at, v_deadline
            USING ERRCODE = 'check_violation';
    END IF;

    -- Art. 20(1)/(2): one cannot apply to a конкурс that was never published.
    IF v_call_status NOT IN ('PUBLISHED', 'ACTIVE') THEN
        RAISE EXCEPTION
            'Art. 20: cannot submit to a конкурс in status %', v_call_status
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$;


CREATE OR REPLACE FUNCTION sce_course_offered_in_semester() RETURNS TRIGGER AS $$
DECLARE
    smin SMALLINT;
    smax SMALLINT;
    is_active BOOLEAN;
BEGIN
    -- V27: signing or unsigning a row does not re-pick its course.
    IF TG_OP = 'UPDATE'
       AND NEW.course_id IS NOT DISTINCT FROM OLD.course_id
       AND NEW.semester  IS NOT DISTINCT FROM OLD.semester THEN
        RETURN NEW;
    END IF;

    SELECT semester_min, semester_max, active
      INTO smin, smax, is_active
      FROM course WHERE id = NEW.course_id;

    IF NOT is_active THEN
        RAISE EXCEPTION 'course % is not active', NEW.course_id
            USING ERRCODE = 'check_violation';
    END IF;

    IF NEW.semester < smin OR NEW.semester > smax THEN
        RAISE EXCEPTION 'course % is offered in semesters %-%, not %',
            NEW.course_id, smin, smax, NEW.semester
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
