-- H.3b: the constraints of V22__professor_and_courses.sql that no test named yet, each named by the
-- check that proves it fires. Run by SqlScriptTest on a fresh, fully migrated database.
--
-- The course catalogue of the elaborate (Табела 7.1): professors, courses and who teaches them,
-- and mentor as the accredited role on top of a professor. Ids from 9901 up stay clear of the
-- seeded catalogue.

CREATE OR REPLACE FUNCTION expect_rejected_by(p_label text, p_name text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
DECLARE v_con text; v_ctx text; v_msg text; v_fn text;
BEGIN
    BEGIN EXECUTE p_sql; SET CONSTRAINTS ALL IMMEDIATE;   -- deferred triggers fire here, inside the block
    EXCEPTION WHEN others THEN
        GET STACKED DIAGNOSTICS v_con = CONSTRAINT_NAME, v_ctx = PG_EXCEPTION_CONTEXT, v_msg = MESSAGE_TEXT;
        IF SQLSTATE LIKE '42%' THEN
            RETURN 'FAIL   ' || p_label || '   <-- the test SQL itself is broken (' || v_msg || ')';
        END IF;
        IF v_con = p_name THEN RETURN 'PASS   ' || p_label || '   [' || p_name || ']'; END IF;
        SELECT p.proname INTO v_fn FROM pg_trigger t JOIN pg_proc p ON p.oid = t.tgfoid
         WHERE t.tgname = p_name AND NOT t.tgisinternal LIMIT 1;
        IF v_fn IS NOT NULL AND v_ctx LIKE '%function ' || v_fn || '(%' THEN
            RETURN 'PASS   ' || p_label || '   [' || p_name || ']';
        END IF;
        RETURN 'FAIL   ' || p_label || '   <-- rejected, but not by ' || p_name || ': '
               || COALESCE(NULLIF(v_con, ''), v_msg);
    END;
    RETURN 'FAIL   ' || p_label || '   <-- ACCEPTED but must be REJECTED by ' || p_name;
END; $$;
CREATE OR REPLACE FUNCTION expect_accept(p_label text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
    BEGIN EXECUTE p_sql; SET CONSTRAINTS ALL IMMEDIATE; EXCEPTION WHEN others THEN
        RETURN 'FAIL   ' || p_label || '   <-- REJECTED (' || SQLERRM || ')'; END;
    RETURN 'PASS   ' || p_label;
END; $$;

-- ---------------------------------------------------------------- seed
INSERT INTO professor (id, first_name, last_name, email, title)
VALUES (9901, 'Наставник', 'Тестовски', 'h3b-prof@finki.ukim.mk', 'проф. д-р');
INSERT INTO course (id, code, name, ects, catalogue, mandatory, semester_min, semester_max)
VALUES (9901, 'H3B-K1', 'Напреден предмет', 6, 'KNI', FALSE, 1, 2);

\echo ''
\echo '=================== professor ==================='
SELECT expect_rejected_by('a professor has a first name',
  'professor_first_name_ck',
  $$INSERT INTO professor (first_name, last_name) VALUES ('  ', 'Тестовски')$$);
SELECT expect_rejected_by('and a last name',
  'professor_last_name_ck',
  $$INSERT INTO professor (first_name, last_name) VALUES ('Наставник', '')$$);

\echo ''
\echo '=================== mentor ==================='
SELECT expect_rejected_by('a mentor is a professor who exists',
  'mentor_professor_fk',
  $$INSERT INTO mentor (professor_id) VALUES (999999)$$);

\echo ''
\echo '=================== course ==================='
SELECT expect_rejected_by('a course has a name',
  'course_name_ck',
  $$INSERT INTO course (name, ects, catalogue, mandatory, semester_min, semester_max)
    VALUES (' ', 6, 'KNI', FALSE, 1, 2)$$);
SELECT expect_rejected_by('it carries ECTS',
  'course_ects_ck',
  $$INSERT INTO course (name, ects, catalogue, mandatory, semester_min, semester_max)
    VALUES ('Предмет', 0, 'KNI', FALSE, 1, 2)$$);
SELECT expect_rejected_by('it is in one of the elaborate''s catalogues',
  'course_catalogue_ck',
  $$INSERT INTO course (name, ects, catalogue, mandatory, semester_min, semester_max)
    VALUES ('Предмет', 6, 'MATH', FALSE, 1, 2)$$);
SELECT expect_rejected_by('it is offered within semesters I–VI',
  'course_semester_ck',
  $$INSERT INTO course (name, ects, catalogue, mandatory, semester_min, semester_max)
    VALUES ('Предмет', 6, 'KNI', FALSE, 1, 7)$$);
SELECT expect_rejected_by('in an order that makes sense',
  'course_semester_ck',
  $$INSERT INTO course (name, ects, catalogue, mandatory, semester_min, semester_max)
    VALUES ('Предмет', 6, 'KNI', FALSE, 3, 2)$$);

\echo ''
\echo '=================== course_teacher ==================='
SELECT expect_rejected_by('a teacher teaches a course that exists',
  'course_teacher_course_fk',
  $$INSERT INTO course_teacher (course_id, professor_id) VALUES (999999, 9901)$$);
SELECT expect_rejected_by('and is a professor who exists',
  'course_teacher_professor_fk',
  $$INSERT INTO course_teacher (course_id, professor_id) VALUES (9901, 999999)$$);
SELECT expect_rejected_by('a teaching load is a share between 1 and 100',
  'course_teacher_load_ck',
  $$INSERT INTO course_teacher (course_id, professor_id, load_pct) VALUES (9901, 9901, 0)$$);
SELECT expect_accept('the whole of it',
  $$INSERT INTO course_teacher (course_id, professor_id, load_pct) VALUES (9901, 9901, 100)$$);
