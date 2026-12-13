-- V76__every_student_has_a_semester.sql
--
-- A42.0d. Every student has a current semester (Art. 42: seminars in III and V, conferences in
-- II, IV and VI). V71 starts a new student in I, and left the semester of everyone enrolled
-- before it empty until staff confirmed one.
--
-- DECIDED by the project owner, 2026-12-13:
--   * a student who enrols is in semester I (V71's default, unchanged);
--   * a student enrolled before V71 gets the semester they are in by now. Whoever started in
--     October 2024 is in V, the third year, in December 2026.
--
-- HOW IT IS CALCULATED, once, for the students V71 left empty:
--   * from the start of teaching of the конкурс, as the Art. 76(1) рок is (question #15), or
--     from the enrolment where the конкурс has none;
--   * one semester for every six full months. The real calendar of semesters is not recorded;
--   * time in мирување (Art. 77) or прекин (Art. 79) does not count: no semester was enrolled;
--   * never past VI, the last (Art. 42, V71).
-- It is an estimate: nothing here knows of a semester the student failed to enrol. Staff
-- correct it on /students/{id}. The student_semester_change row says it was calculated, so it
-- cannot be taken for something a person recorded. A semester somebody did record is not touched,
-- and nothing advances a semester by itself afterwards.
--
-- A status that has ended (Art. 86) is the exception. That person is in no semester, and nobody
-- can correct it afterwards (V71 refuses), so an empty one stays empty.

-- V71's guard asks which member of staff records the change, and here nobody does.
ALTER TABLE doctoral_student DISABLE TRIGGER student_semester_guard_tg;

WITH paused AS (
    SELECT doctoral_student_id AS student_id, COALESCE(ended_on, CURRENT_DATE) - started_on AS days
      FROM doctoral_student_hold
    UNION ALL
    SELECT student_id, until - since
      FROM (SELECT doctoral_student_id AS student_id, to_status, changed_at::date AS since,
                   COALESCE(lead(changed_at::date) OVER (PARTITION BY doctoral_student_id ORDER BY changed_at, id),
                            CURRENT_DATE) AS until
              FROM doctoral_student_status_change) history
     WHERE to_status = 'INTERRUPTED'
), studying AS (
    SELECT s.id,
           age(CURRENT_DATE, COALESCE(c.teaching_starts_on, s.enrolled_at::date)
                             + COALESCE((SELECT sum(p.days)::int FROM paused p WHERE p.student_id = s.id), 0)) AS time
      FROM doctoral_student s
      LEFT JOIN application a          ON a.id = s.application_id
      LEFT JOIN call_study_program csp ON csp.id = a.call_study_program_id
      LEFT JOIN call c                 ON c.id = csp.call_id
     WHERE s.current_semester IS NULL AND s.academic_status <> 'ENDED'
), calculated AS (
    UPDATE doctoral_student s
       SET current_semester = LEAST(6, GREATEST(1,
               1 + floor((extract(YEAR FROM t.time) * 12 + extract(MONTH FROM t.time)) / 6)))::smallint
      FROM studying t
     WHERE t.id = s.id
    RETURNING s.id, s.current_semester
)
INSERT INTO student_semester_change (student_id, from_semester, to_semester, actor_user, actor_role, note)
SELECT id, NULL, current_semester, 'V76', 'SYSTEM',
       'Пресметано од почетокот на наставата, без времето во мирување или прекин. Не е потврдено од службата.'
  FROM calculated;

ALTER TABLE doctoral_student ENABLE TRIGGER student_semester_guard_tg;

ALTER TABLE doctoral_student
    ADD CONSTRAINT student_semester_known_ck
        CHECK (current_semester IS NOT NULL OR academic_status = 'ENDED');

COMMENT ON COLUMN doctoral_student.current_semester IS
    'I to VI. Starts at I (V71) and changes only when staff record another, with a reason. Calculated once for students enrolled before V71 (V76). NULL only for a status that ended before V76.';
