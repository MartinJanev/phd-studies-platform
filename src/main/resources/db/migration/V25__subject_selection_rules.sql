-- ---------------------------------------------------------------------------
-- V25 — правила при изборот на стручните предмети
--
-- Source: the elaborate, page 18, immediately after Табела 6.1:
--
--   • Секој кандидат треба да има минимум 3 (тројца) различни наставници на
--     изборните предмети.
--   • Еден наставник смее да се појави на најмногу 2 изборни стручни предмети
--     на еден кандидат.
--   • Дозволено е максимално 2 (два) стручни изборни предмети да се изберат и
--     од друга студиска програма од трет циклус студии при ФИНКИ.
--   • Во случај на избор на предмети од друга студиска програма, Советот на
--     докторски студии го разгледува изборот на кандидатот.
--
-- These are the elaborate's rules, not the Правилник's. No article to cite.
--
-- WHERE EACH ONE IS ENFORCED, and why they are not all alike:
--
--   Rules 2 and 3 are UPPER bounds — adding a subject is what breaks them — so
--   they are triggers that fire on insert and reject immediately.
--
--   Rule 1 is a LOWER bound. It cannot fire on insert: a candidate with one
--   elective chosen has one teacher, and that is a selection in progress, not a
--   violation. It is therefore checked when the mentor SIGNS, which is the act
--   that closes the selection. Below, and in the domain layer.
--
--   Rule 4 is not a constraint at all — it is a review obligation on the Совет.
--   It is exposed as a view for the UI to surface; building the review workflow
--   itself is out of scope and recorded in TASKS.md.
--
-- "Изборни" throughout means catalogue IN ('KNI','INF','GENERIC') — the
-- задолжителни of Табела 6.1 (CORE) are not chosen and so are not counted by
-- any of these rules.
-- ---------------------------------------------------------------------------


-- ---------------------------------------------------------------------------
-- Rule 2 — one teacher on at most 2 of a candidate's elective subjects.
-- Rule 3 — at most 2 electives from another study programme (ИНФ).
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION sce_selection_upper_bounds() RETURNS TRIGGER AS $$
DECLARE
    inf_count      INTEGER;
    worst_teacher  RECORD;
BEGIN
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

-- AFTER, not BEFORE: both checks count the row being added, so it has to be
-- visible to the aggregate.
CREATE CONSTRAINT TRIGGER sce_selection_upper_bounds_trg
    AFTER INSERT OR UPDATE OF course_id, application_id ON student_course_enrolment
    FOR EACH ROW EXECUTE FUNCTION sce_selection_upper_bounds();


-- ---------------------------------------------------------------------------
-- Rule 1 — at least 3 different teachers across the candidate's electives,
-- checked at the moment of signing.
--
-- Counted over DISTINCT professors on the candidate's elective subjects. A
-- course with two teachers contributes both, which is what makes the rule
-- satisfiable with fewer than three courses.
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION sce_min_distinct_teachers_on_sign() RETURNS TRIGGER AS $$
DECLARE
    teacher_count INTEGER;
BEGIN
    -- Only when a signature is being applied (not on withdrawal, not on re-save).
    IF NEW.signed_at IS NULL OR OLD.signed_at IS NOT NULL THEN
        RETURN NEW;
    END IF;

    SELECT count(DISTINCT ct.professor_id) INTO teacher_count
      FROM student_course_enrolment e
      JOIN course c          ON c.id = e.course_id
      JOIN course_teacher ct ON ct.course_id = c.id
     WHERE e.application_id = NEW.application_id
       AND c.catalogue IN ('KNI', 'INF', 'GENERIC');

    IF teacher_count < 3 THEN
        RAISE EXCEPTION
            'секој кандидат треба да има минимум 3 различни наставници на изборните предмети (има %)',
            teacher_count
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER sce_min_distinct_teachers_on_sign_trg
    BEFORE UPDATE OF signed_at, signed_by ON student_course_enrolment
    FOR EACH ROW EXECUTE FUNCTION sce_min_distinct_teachers_on_sign();


-- ---------------------------------------------------------------------------
-- Rule 4 — selections the Совет на докторски студии must review.
--
-- A view, not a constraint: choosing from another programme is allowed, it
-- merely obliges the Совет to check that the syllabi do not overlap. The UI
-- surfaces this; the review workflow itself is not built.
-- ---------------------------------------------------------------------------
CREATE VIEW selection_needing_council_review AS
SELECT e.application_id,
       count(*) FILTER (WHERE c.catalogue = 'INF') AS courses_from_other_program,
       bool_or(e.signed_at IS NOT NULL)            AS any_signed
  FROM student_course_enrolment e
  JOIN course c ON c.id = e.course_id
 GROUP BY e.application_id
HAVING count(*) FILTER (WHERE c.catalogue = 'INF') > 0;

COMMENT ON VIEW selection_needing_council_review IS
    'Elaborate p.18: choosing courses from another study programme obliges the Совет на докторски студии to review the selection for syllabus overlap.';
