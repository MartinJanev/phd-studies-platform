-- RC.17b (PSF-17): a course's attempts and grades, as docs/notes/rc17-credits-design.md §4.2 proposes.
--
-- Art. 72 and 85(3): a passed course carries its grade into the уверение. Art. 74(2): a subject that
-- is not completed is re-enrolled in the next semester; 74(3) halves its fee, so attempt_no > 1 is
-- that flag. Art. 78(2): a student on hold may still sit exams. student_course_enrolment stays the
-- student's choice of a subject (V24); an attempt is what happened to it in one semester.
--
-- The proposal's open questions, read the cheapest reversible way (open-regulatory-questions.md #29):
--   Q1  the служба records results, from the signed записник: a row in student_record_keeper;
--   Q2  grades 6–10; a fail is NOT_COMPLETED, without a grade;
--   Q15 a subject with an attempt cannot be dropped (the FK restricts the RC.13b drop);
--   Q18 the служба creates the first attempt when it records the first outcome; nothing is back-filled.

INSERT INTO student_record_keeper (record, actor_role) VALUES ('COURSE_RESULT', 'ADMIN_OFFICE');

CREATE TABLE course_attempt (
    id             BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    enrolment_id   BIGINT       NOT NULL,
    attempt_no     SMALLINT     NOT NULL,           -- set by the guard
    study_semester SMALLINT     NOT NULL,           -- the semester of study it runs in; set by the guard
    outcome        VARCHAR(16)  NOT NULL DEFAULT 'ENROLLED',
    grade          SMALLINT,
    ects_earned    NUMERIC(4,2),                    -- course.ects when PASSED, snapshotted by the guard
    record_ref     VARCHAR(255),                    -- the записник or индекс the result was taken from
    decided_by     VARCHAR(255),
    decided_role   VARCHAR(32),
    decided_at     TIMESTAMPTZ,
    created_by     VARCHAR(255) NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    -- RESTRICT: the attempts are the student's academic record and outlive a dropped subject (Q15).
    CONSTRAINT course_attempt_enrolment_fk
        FOREIGN KEY (enrolment_id) REFERENCES student_course_enrolment (id) ON DELETE RESTRICT,
    CONSTRAINT course_attempt_decided_role_fk FOREIGN KEY (decided_role) REFERENCES actor_role (code),
    CONSTRAINT course_attempt_no_uq UNIQUE (enrolment_id, attempt_no),
    CONSTRAINT course_attempt_no_ck CHECK (attempt_no >= 1),
    CONSTRAINT course_attempt_semester_ck CHECK (study_semester BETWEEN 1 AND 6),
    CONSTRAINT course_attempt_outcome_ck CHECK (outcome IN ('ENROLLED', 'PASSED', 'NOT_COMPLETED')),
    CONSTRAINT course_attempt_grade_ck CHECK (grade BETWEEN 6 AND 10),
    -- Each on its own: a single "= (grade AND ects)" would let a failed attempt carry a grade.
    CONSTRAINT course_attempt_passed_ck CHECK ((outcome = 'PASSED') = (grade IS NOT NULL)
                                               AND (outcome = 'PASSED') = (ects_earned IS NOT NULL)),
    -- A decided attempt names who decided, when, and from which record.
    CONSTRAINT course_attempt_decided_ck CHECK ((outcome = 'ENROLLED') = (decided_at IS NULL)
        AND (outcome = 'ENROLLED' OR (decided_by IS NOT NULL AND decided_role IS NOT NULL
                                      AND btrim(coalesce(record_ref, '')) <> '')))
);
COMMENT ON TABLE course_attempt IS
    'RC.17b: one attempt at a signed subject, per semester of study. Art. 72, 74(2)-(3), 78(2), 85(3).';

-- The single funnel for attempts. Numbers them, places them in a semester, stamps the decision and
-- snapshots the ECTS, so none of it is trusted from the caller.
CREATE FUNCTION guard_course_attempt() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    v_role               text;
    v_prev               course_attempt%ROWTYPE;
    v_subject_semester   smallint;
    v_student_semester   smallint;
BEGIN
    IF TG_OP <> 'INSERT' THEN
        IF current_setting('app.admin_override', true) = 'true' THEN
            RETURN CASE TG_OP WHEN 'DELETE' THEN OLD ELSE NEW END;
        END IF;
        IF TG_OP = 'DELETE' OR OLD.outcome <> 'ENROLLED'
           OR ROW(NEW.enrolment_id, NEW.attempt_no, NEW.study_semester, NEW.created_by, NEW.created_at)
              IS DISTINCT FROM ROW(OLD.enrolment_id, OLD.attempt_no, OLD.study_semester, OLD.created_by, OLD.created_at) THEN
            RAISE EXCEPTION 'violates constraint "course_attempt_frozen"'
                USING ERRCODE = 'check_violation', CONSTRAINT = 'course_attempt_frozen';
        END IF;
    END IF;

    v_role := record_keeper('COURSE_RESULT', 'course_attempt_recorder');

    IF TG_OP = 'INSERT' THEN
        -- Locking the subject serialises two attempts recorded at once.
        SELECT e.semester, s.current_semester INTO v_subject_semester, v_student_semester
          FROM student_course_enrolment e JOIN doctoral_student s ON s.application_id = e.application_id
         WHERE e.id = NEW.enrolment_id AND e.signed_at IS NOT NULL
           AND s.academic_status IN ('ENROLLED_DOCTORAL', 'ON_HOLD')
           FOR NO KEY UPDATE OF e;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'violates constraint "course_attempt_enrolment"'
                USING ERRCODE = 'check_violation', CONSTRAINT = 'course_attempt_enrolment';
        END IF;
        SELECT * INTO v_prev FROM course_attempt WHERE enrolment_id = NEW.enrolment_id
         ORDER BY attempt_no DESC LIMIT 1;
        IF v_prev.id IS NULL THEN
            NEW.attempt_no := 1;
            NEW.study_semester := v_subject_semester;
        ELSIF v_prev.outcome = 'NOT_COMPLETED' AND v_student_semester > v_prev.study_semester THEN
            NEW.attempt_no := v_prev.attempt_no + 1;
            NEW.study_semester := v_student_semester;
        ELSE
            RAISE EXCEPTION 'violates constraint "course_attempt_sequence"'
                USING ERRCODE = 'check_violation', CONSTRAINT = 'course_attempt_sequence';
        END IF;
        NEW.created_by := current_setting('app.actor_user', true);
        NEW.created_at := now();
    END IF;

    IF NEW.outcome = 'ENROLLED' THEN
        NEW.decided_by := NULL; NEW.decided_role := NULL; NEW.decided_at := NULL; NEW.ects_earned := NULL;
    ELSE
        NEW.decided_by := current_setting('app.actor_user', true);
        NEW.decided_role := v_role;
        NEW.decided_at := now();
        NEW.ects_earned := CASE WHEN NEW.outcome = 'PASSED' THEN
            (SELECT c.ects FROM student_course_enrolment e JOIN course c ON c.id = e.course_id
              WHERE e.id = NEW.enrolment_id) END;
    END IF;
    RETURN NEW;
END; $$;

CREATE TRIGGER course_attempt_guard_tg BEFORE INSERT OR UPDATE OR DELETE ON course_attempt
    FOR EACH ROW EXECUTE FUNCTION guard_course_attempt();
