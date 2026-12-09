-- V41__subject_rules_per_regulation.sql
--
-- RC.4 and RC.5. The subject selection, held to the Правилник as well as to the elaborate.
--
-- ============================================================================
-- RC.4 — Art. 38(3): generic courses do not count against a teacher
-- ============================================================================
-- „Еден студент на докторски студии кај еден наставник, може да посетува и да полага
-- најмногу два предмета, при што наставата за предметите за стекнување генерички знаења
-- не се земаат предвид.“ V25 (and V30 after it) counted catalogue GENERIC in rule 2, so a
-- teacher of the generic elective who also taught two advanced courses blocked the third
-- pick. The elaborate agrees with the Правилник here: its rule 2 speaks of „изборни
-- СТРУЧНИ предмети“. Rule 2 now counts KNI and INF only.
--
-- Rule 1 (at least three different teachers „на изборните предмети“) is left as V25 wrote
-- it, counting the generic elective too. The elaborate does not say „стручни“ there, and the
-- Правилник has no such rule. That reading is open question #17.
--
-- ============================================================================
-- RC.5 — Art. 34(1) the structure, Art. 74(1) the semester cap
-- ============================================================================
-- Art. 34(1): the academic training is the two mandatory courses (Етика, Методологија), „еден
-- изборен предмет за стекнување генерички знаења“ and „пет предмети … за стекнување напредни
-- знаења“ — 3 + 3 + 6 + 5×6 = 42 ECTS (Art. 33(2)). Art. 74(1): „Студентите во еден семестар
-- запишуваат до 30 ЕКТС-кредити.“ Nothing enforced either: a mentor could sign a selection
-- with no Етика, two generic courses, or 48 ECTS in one semester.
--
--   * Upper bounds — at most N generic, at most M advanced, at most the cap per semester —
--     are refused on the pick, in sce_selection_upper_bounds() with the other upper bounds.
--   * The lower bound — every mandatory course, exactly N generic, exactly M advanced — can
--     only be judged when the choice is closed, so it is checked on signing, beside V25's
--     teacher rule.
--
-- THE NUMBERS ARE DATA. They live on study_program (conventions: no legal number in code),
-- defaulting to the Правилник's. The mandatory courses are the catalogue's own
-- `course.mandatory` rows (V23 seeds ДОК-Г1 and ДОК-Г2).

ALTER TABLE study_program
    ADD COLUMN semester_ects_max   NUMERIC(5,2) NOT NULL DEFAULT 30,
    ADD COLUMN generic_electives   SMALLINT     NOT NULL DEFAULT 1,
    ADD COLUMN advanced_electives  SMALLINT     NOT NULL DEFAULT 5,
    ADD CONSTRAINT study_program_semester_ects_max_ck CHECK (semester_ects_max > 0),
    ADD CONSTRAINT study_program_electives_ck CHECK (generic_electives >= 0 AND advanced_electives >= 0);

COMMENT ON COLUMN study_program.semester_ects_max  IS 'Art. 74(1): at most this many ECTS enrolled per semester';
COMMENT ON COLUMN study_program.generic_electives  IS 'Art. 34(1): generic electives in the academic training';
COMMENT ON COLUMN study_program.advanced_electives IS 'Art. 34(1): advanced courses in the academic training';


-- ----------------------------------------------------------------------------
-- The upper bounds, on every pick. V30's body, with rule 2 narrowed and three more bounds.
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION sce_selection_upper_bounds() RETURNS TRIGGER AS $$
DECLARE
    inf_count      INTEGER;
    worst_teacher  RECORD;
    v_program      RECORD;
    v_generic      INTEGER;
    v_advanced     INTEGER;
    v_semester     NUMERIC;
BEGIN
    -- TX.14 (V30): serialise picks per candidate, so concurrent picks cannot both pass.
    PERFORM 1 FROM application WHERE id = NEW.application_id FOR NO KEY UPDATE;

    SELECT sp.semester_ects_max, sp.generic_electives, sp.advanced_electives
      INTO v_program
      FROM application a
      JOIN call_study_program csp ON csp.id = a.call_study_program_id
      JOIN study_program sp       ON sp.id = csp.study_program_id
     WHERE a.id = NEW.application_id;

    -- First, so a pick that overfills the semester is told that, whatever else it breaks.
    -- Art. 74(1) — „во еден семестар запишуваат до 30 ЕКТС-кредити“ (RC.5).
    SELECT coalesce(sum(c.ects), 0) INTO v_semester
      FROM student_course_enrolment e
      JOIN course c ON c.id = e.course_id
     WHERE e.application_id = NEW.application_id
       AND e.semester = NEW.semester;

    IF v_semester > v_program.semester_ects_max THEN
        RAISE EXCEPTION
            'чл. 74 ст. 1: во еден семестар се запишуваат до % ЕКТС-кредити (семестар % би имал %)',
            v_program.semester_ects_max, NEW.semester, v_semester
            USING ERRCODE = 'check_violation';
    END IF;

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

    -- Rule 2 — no teacher on more than two of this candidate's ADVANCED courses. Art. 38(3):
    -- the generic courses „не се земаат предвид“ (RC.4).
    SELECT ct.professor_id, count(*) AS n
      INTO worst_teacher
      FROM student_course_enrolment e
      JOIN course c        ON c.id = e.course_id
      JOIN course_teacher ct ON ct.course_id = c.id
     WHERE e.application_id = NEW.application_id
       AND c.catalogue IN ('KNI', 'INF')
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

    -- Art. 34(1) — no more generic or advanced courses than the academic training has.
    SELECT count(*) FILTER (WHERE c.catalogue = 'GENERIC'),
           count(*) FILTER (WHERE c.catalogue IN ('KNI', 'INF'))
      INTO v_generic, v_advanced
      FROM student_course_enrolment e
      JOIN course c ON c.id = e.course_id
     WHERE e.application_id = NEW.application_id;

    IF v_generic > v_program.generic_electives THEN
        RAISE EXCEPTION
            'чл. 34 ст. 1: академската обука има % изборен предмет за генерички знаења (избрани %)',
            v_program.generic_electives, v_generic
            USING ERRCODE = 'check_violation';
    END IF;
    IF v_advanced > v_program.advanced_electives THEN
        RAISE EXCEPTION
            'чл. 34 ст. 1: академската обука има % предмети за напредни знаења (избрани %)',
            v_program.advanced_electives, v_advanced
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- Moving a pick to another semester changes that semester's total, so the trigger now
-- watches `semester` too. AFTER, as in V25: the row being added must be in the aggregate.
DROP TRIGGER sce_selection_upper_bounds_trg ON student_course_enrolment;
CREATE CONSTRAINT TRIGGER sce_selection_upper_bounds_trg
    AFTER INSERT OR UPDATE OF course_id, application_id, semester ON student_course_enrolment
    FOR EACH ROW EXECUTE FUNCTION sce_selection_upper_bounds();


-- ----------------------------------------------------------------------------
-- The lower bound, on signing: Art. 34(1)'s whole structure must be there.
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION sce_structure_on_sign() RETURNS TRIGGER AS $$
DECLARE
    v_program  RECORD;
    v_missing  INTEGER;
    v_generic  INTEGER;
    v_advanced INTEGER;
BEGIN
    -- Only when a signature is being applied (not on withdrawal, not on re-save) — V25's rule.
    IF NEW.signed_at IS NULL OR OLD.signed_at IS NOT NULL THEN
        RETURN NEW;
    END IF;

    SELECT sp.generic_electives, sp.advanced_electives
      INTO v_program
      FROM application a
      JOIN call_study_program csp ON csp.id = a.call_study_program_id
      JOIN study_program sp       ON sp.id = csp.study_program_id
     WHERE a.id = NEW.application_id;

    SELECT count(*) INTO v_missing
      FROM course c
     WHERE c.mandatory AND c.active
       AND NOT EXISTS (SELECT 1 FROM student_course_enrolment e
                        WHERE e.application_id = NEW.application_id AND e.course_id = c.id);

    SELECT count(*) FILTER (WHERE c.catalogue = 'GENERIC'),
           count(*) FILTER (WHERE c.catalogue IN ('KNI', 'INF'))
      INTO v_generic, v_advanced
      FROM student_course_enrolment e
      JOIN course c ON c.id = e.course_id
     WHERE e.application_id = NEW.application_id;

    IF v_missing > 0 OR v_generic <> v_program.generic_electives
                     OR v_advanced <> v_program.advanced_electives THEN
        RAISE EXCEPTION
            'чл. 34 ст. 1: изборот не е комплетен — недостасуваат % задолжителни; генерички % од %; напредни % од %',
            v_missing, v_generic, v_program.generic_electives, v_advanced, v_program.advanced_electives
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- Named to fire after V25's sce_min_distinct_teachers_on_sign_trg (triggers of one event fire
-- in name order), so a selection short of teachers is told that first.
CREATE TRIGGER sce_structure_on_sign_trg
    BEFORE UPDATE OF signed_at, signed_by ON student_course_enrolment
    FOR EACH ROW EXECUTE FUNCTION sce_structure_on_sign();
