-- Tests for V41__subject_rules_per_regulation.sql (RC.4, RC.5). Run by SqlScriptTest on a
-- fresh, fully migrated database. SubjectEnrolmentTest drives the same rules through the
-- service; this file pins the database alone.
--
-- Art. 38(3): generic courses do not count against a teacher. Art. 34(1): two mandatory, one
-- generic, five advanced. Art. 74(1): at most 30 ECTS in one semester.

CREATE OR REPLACE FUNCTION expect_reject(p_label text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
    BEGIN EXECUTE p_sql; EXCEPTION WHEN others THEN IF SQLSTATE LIKE '42%' THEN RETURN 'FAIL   ' || p_label || '   <-- the test SQL itself is broken (' || SQLERRM || ')'; END IF; RETURN 'PASS   ' || p_label; END;
    RETURN 'FAIL   ' || p_label || '   <-- ACCEPTED but must be REJECTED';
END; $$;

CREATE OR REPLACE FUNCTION expect_accept(p_label text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
    BEGIN EXECUTE p_sql; EXCEPTION WHEN others THEN
        RETURN 'FAIL   ' || p_label || '   <-- REJECTED (' || SQLERRM || ')'; END;
    RETURN 'PASS   ' || p_label;
END; $$;

-- ---------------------------------------------------------------- seed
-- V23 has seeded the real catalogue; these tests use their own courses only.
UPDATE course SET active = FALSE;

INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
VALUES (91, 'TST', 'Тест', 'Test', 3, 180);
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date,
                  enrollment_deadline, selection_criteria)
VALUES (91, '2098/2099', 'Конкурс', 'Call', 'ACTIVE', DATE '2098-03-01', DATE '2098-10-01',
        TIMESTAMPTZ '2098-04-30 23:59+02', TIMESTAMPTZ '2098-05-15 12:00+02',
        TIMESTAMPTZ '2098-05-25 23:59+02', TIMESTAMPTZ '2098-06-10 12:00+02',
        TIMESTAMPTZ '2098-09-15 23:59+02', 'Просек.');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (91, 91, 91, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
VALUES (91, 'Ана', 'С', 'ana91@e.mk', DATE '1998-04-12', 'MK', 'NATIONAL_ID', '91');
-- V57 seeds the elaborate's mentors (ids 1-46); this script uses its own.
DELETE FROM mentor;
INSERT INTO professor (id, first_name, last_name, email) VALUES
  (91,'А','А','a91@e.mk'), (92,'Б','Б','b91@e.mk'), (93,'В','В','c91@e.mk'), (94,'Г','Г','d91@e.mk');
-- An accepted candidate has a proposed mentor with a place (V3, Art. 20(3)).
INSERT INTO mentor (id, professor_id, active) VALUES (91, 91, TRUE);
INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (91, 91, 5);
-- FINAL_ACCEPTED: V24 lets subjects be chosen from there. Inserted directly; V2 guards UPDATEs.
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at,
                         proposed_mentor_id)
VALUES (91, 91, 91, 'TST-0091', 'FINAL_ACCEPTED', TIMESTAMPTZ '2098-04-20 10:00+02', 91);

INSERT INTO course (id, code, name, ects, catalogue, mandatory, semester_min, semester_max) VALUES
  (9101,'T-Г1','Етика',3,'CORE',TRUE,1,1),
  (9102,'T-Г2','Методологија',3,'CORE',TRUE,1,1),
  (9111,'T-G1','Генерички 1',6,'GENERIC',FALSE,1,1),
  (9112,'T-G2','Генерички 2',6,'GENERIC',FALSE,1,1),
  (9121,'T-K1','Напреден 1',6,'KNI',FALSE,1,2),
  (9122,'T-K2','Напреден 2',6,'KNI',FALSE,1,2),
  (9123,'T-K3','Напреден 3',6,'KNI',FALSE,1,2),
  (9124,'T-K4','Напреден 4',6,'KNI',FALSE,1,2),
  (9125,'T-K5','Напреден 5',6,'KNI',FALSE,1,2),
  (9126,'T-K6','Напреден 6',6,'KNI',FALSE,1,2);
INSERT INTO course_teacher (course_id, professor_id, load_pct) VALUES
  (9101,91,100), (9102,92,100), (9111,91,100), (9112,92,100),
  (9121,91,100), (9122,91,100), (9123,92,100), (9124,93,100), (9125,94,100), (9126,94,100);

CREATE OR REPLACE FUNCTION pick(p_course BIGINT, p_semester INT) RETURNS text LANGUAGE sql AS $$
    SELECT format($q$INSERT INTO student_course_enrolment (application_id, course_id, semester, academic_year, selected_by)
                     VALUES (91, %s, %s, '2098/2099', 'mentor')$q$, p_course, p_semester);
$$;

\echo ''
\echo '=================== configuration (study_program) ==================='
SELECT CASE WHEN semester_ects_max = 30 AND generic_electives = 1 AND advanced_electives = 5
            THEN 'PASS   a study programme defaults to Art. 74(1) and Art. 34(1)'
            ELSE 'FAIL   defaults are ' || semester_ects_max || '/' || generic_electives || '/' || advanced_electives END
  FROM study_program WHERE id = 91;
SELECT expect_reject('a semester cap of zero is refused (study_program_semester_ects_max_ck)',
  $$UPDATE study_program SET semester_ects_max = 0 WHERE id = 91$$);
SELECT expect_reject('a negative number of electives is refused (study_program_electives_ck)',
  $$UPDATE study_program SET advanced_electives = -1 WHERE id = 91$$);

\echo ''
\echo '=================== Art. 38(3): generic courses are not counted per teacher (sce_selection_upper_bounds_trg) ==================='
SELECT expect_accept('teacher 91: the generic course',      pick(9111, 1));
SELECT expect_accept('teacher 91: a first advanced course', pick(9121, 1));
SELECT expect_accept('teacher 91: a second advanced course, the generic one not counted', pick(9122, 1));

\echo ''
\echo '=================== Art. 34(1): upper bounds on the pick ==================='
SELECT expect_reject('a second generic course is refused', pick(9112, 1));
SELECT expect_accept('mandatory: Етика',        pick(9101, 1));
SELECT expect_accept('mandatory: Методологија', pick(9102, 1));
SELECT expect_accept('advanced 3 (semester I reaches 30)', pick(9123, 1));

\echo ''
\echo '=================== Art. 74(1): at most 30 ECTS in a semester ==================='
SELECT expect_reject('a seventh course in semester I (36 ECTS) is refused', pick(9124, 1));
SELECT expect_accept('advanced 4 in semester II', pick(9124, 2));
SELECT expect_reject('moving a pick into a full semester is refused too',
  $$UPDATE student_course_enrolment SET semester = 1 WHERE application_id = 91 AND course_id = 9124$$);

\echo ''
\echo '=================== Art. 34(1): the structure, on signing (sce_structure_on_sign_trg) ==================='
SELECT expect_reject('four advanced courses: signing is refused',
  $$UPDATE student_course_enrolment SET signed_by = 'mentor', signed_at = now() WHERE application_id = 91 AND course_id = 9101$$);
SELECT expect_accept('advanced 5 in semester II', pick(9125, 2));
SELECT expect_reject('a sixth advanced course is refused', pick(9126, 2));
SELECT expect_accept('the whole structure signs (past sce_min_distinct_teachers_on_sign_trg as well)',
  $$UPDATE student_course_enrolment SET signed_by = 'mentor', signed_at = now() WHERE application_id = 91$$);
