-- V30__subject_selection_lock.sql
--
-- The elaborate, p.18 (after Табела 6.1) — the subject-selection rules V25 enforces. No
-- article of the Правилник; the source is the elaborate.
--
-- V25's upper bounds (rule 2: one teacher on at most two of a candidate's electives; rule 3:
-- at most two electives from another programme) are aggregates over the candidate's rows,
-- checked without a lock. Two picks made at the same time each counted before the other
-- committed, so both passed and the bound was broken (TX.14). SubjectEnrolmentServiceImpl's
-- Java check has the same blind spot, so the database is what has to close it.
--
-- The function is V25's, unchanged except for the lock at the top. The trigger
-- (sce_selection_upper_bounds_trg) already calls it by name and is not touched.

CREATE OR REPLACE FUNCTION sce_selection_upper_bounds() RETURNS TRIGGER AS $$
DECLARE
    inf_count      INTEGER;
    worst_teacher  RECORD;
BEGIN
    -- TX.14: serialise picks per candidate. Without this, two concurrent transactions each
    -- count before the other commits, both pass, and together break the bound. The lock is
    -- on the candidate's application row, so only picks for the same candidate wait; each
    -- statement below then runs on a fresh READ COMMITTED snapshot and sees the other pick.
    -- NO KEY UPDATE, not UPDATE: every insert's FK check already holds KEY SHARE on this
    -- row, which FOR UPDATE would wait on — two inserts would deadlock on each other.
    PERFORM 1 FROM application WHERE id = NEW.application_id FOR NO KEY UPDATE;

    -- Rule 3 — at most two from the Информатика programme.
    SELECT count(*) INTO inf_count
      FROM student_course_enrolment e
      JOIN course c ON c.id = e.course_id
     WHERE e.application_id = NEW.application_id
       AND c.catalogue = 'INF';

    IF inf_count > 2 THEN
        RAISE EXCEPTION
            'најмногу 2 изборни предмети од друга студиска програма (има %)', inf_count
            USING ERRCODE = 'check_violation';
    END IF;

    -- Rule 2 — no teacher on more than two of this candidate's electives.
    -- A course may have several teachers; each is counted for each of their courses.
    SELECT ct.professor_id, count(*) AS n
      INTO worst_teacher
      FROM student_course_enrolment e
      JOIN course c        ON c.id = e.course_id
      JOIN course_teacher ct ON ct.course_id = c.id
     WHERE e.application_id = NEW.application_id
       AND c.catalogue IN ('KNI', 'INF', 'GENERIC')
     GROUP BY ct.professor_id
     HAVING count(*) > 2
     ORDER BY count(*) DESC
     LIMIT 1;

    IF FOUND THEN
        RAISE EXCEPTION
            'еден наставник смее да се појави на најмногу 2 изборни предмети (наставник % е на %)',
            worst_teacher.professor_id, worst_teacher.n
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
