-- Tests for V72__cross_programme_review.sql (T6.8). Run by SqlScriptTest on a fresh, fully
-- migrated database.
--
-- Elaborate p.18, rule 4: the совет reviews a selection with subjects from another programme.

-- 42501 (insufficient_privilege) is the programme guard's own refusal: psql runs as superuser
-- here, so nothing else raises it.
CREATE OR REPLACE FUNCTION expect_reject(p_label text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
    BEGIN EXECUTE p_sql; EXCEPTION WHEN others THEN IF SQLSTATE LIKE '42%' AND SQLSTATE <> '42501' THEN RETURN 'FAIL   ' || p_label || '   <-- the test SQL itself is broken (' || SQLERRM || ')'; END IF; RETURN 'PASS   ' || p_label; END;
    RETURN 'FAIL   ' || p_label || '   <-- ACCEPTED but must be REJECTED';
END; $$;

CREATE OR REPLACE FUNCTION expect_accept(p_label text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
    BEGIN EXECUTE p_sql; EXCEPTION WHEN others THEN
        RETURN 'FAIL   ' || p_label || '   <-- REJECTED (' || SQLERRM || ')'; END;
    RETURN 'PASS   ' || p_label;
END; $$;

CREATE OR REPLACE FUNCTION expect_true(p_label text, p_ok boolean)
RETURNS text LANGUAGE sql AS $$
    SELECT CASE WHEN p_ok THEN 'PASS   ' ELSE 'FAIL   ' END || p_label;
$$;


-- 721 chose two electives of the programme and one from Информатика; 722 has none from
-- Информатика; 723 has one, but an administrator has moved the application off the final list.
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES (721, 'T72', 'Тест', 'Test', 3, 180);
SET session_replication_role = replica;
INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on, submission_deadline,
                  preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
VALUES (721, '2097/2098', 'Конкурс', 'Call', 'DRAFT', DATE '2097-10-01', TIMESTAMPTZ '2097-04-30 23:59+02',
        TIMESTAMPTZ '2097-05-15 12:00+02', TIMESTAMPTZ '2097-05-25 23:59+02', TIMESTAMPTZ '2097-06-10 12:00+02',
        TIMESTAMPTZ '2097-09-15 23:59+02');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (721, 721, 721, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship, identity_document_type, identity_document_number)
VALUES (721, 'Ана',   'С', 'a72@e.mk', DATE '1997-09-03', 'MK', 'NATIONAL_ID', '7201'),
       (722, 'Бојан', 'П', 'b72@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '7202'),
       (723, 'Вера',  'Т', 'v72@e.mk', DATE '1997-02-02', 'MK', 'NATIONAL_ID', '7203');
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
VALUES (721, 721, 721, 'T72-001', 'FINAL_ACCEPTED',       TIMESTAMPTZ '2097-04-20 10:00+02'),
       (722, 722, 721, 'T72-002', 'FINAL_ACCEPTED',       TIMESTAMPTZ '2097-04-20 10:00+02'),
       (723, 723, 721, 'T72-003', 'PRELIMINARY_ACCEPTED', TIMESTAMPTZ '2097-04-20 10:00+02');
INSERT INTO course (id, name, ects, catalogue, mandatory, semester_min, semester_max) VALUES
       (7201, 'Изборен А',   6, 'KNI',  FALSE, 1, 2), (7202, 'Изборен Б',      6, 'KNI',  FALSE, 1, 2),
       (7203, 'Од друга А',  6, 'INF',  FALSE, 1, 2), (7204, 'Изборен В',      6, 'KNI',  FALSE, 1, 2),
       (7205, 'Задолжителен', 3, 'CORE', TRUE, 1, 1);
INSERT INTO student_course_enrolment (application_id, course_id, semester, academic_year, selected_by) VALUES
       (721, 7201, 1, '2097/2098', 'mentor'), (721, 7202, 1, '2097/2098', 'mentor'),
       (721, 7203, 1, '2097/2098', 'mentor'), (721, 7205, 1, '2097/2098', 'mentor'),
       (722, 7201, 1, '2097/2098', 'mentor'), (723, 7203, 1, '2097/2098', 'mentor');
RESET session_replication_role;

\echo ''
\echo '=================== selection_needing_council_review: what waits ==================='
SELECT expect_true('only a selection with a subject from another programme waits, and only on the final list',
  (SELECT array_agg(application_id ORDER BY application_id) = ARRAY[721::bigint]
     FROM selection_needing_council_review WHERE application_id BETWEEN 721 AND 723));

\echo ''
\echo '=================== cross_programme_review_guard_tg: who and for what ==================='
SELECT expect_reject('cross_programme_review_guard_tg: nobody records a review without acting as the совет',
  $$INSERT INTO cross_programme_review (application_id, outcome, reviewed_by) VALUES (721, 'NO_OVERLAP', 'sovet')$$);
SET app.actor_role = 'COORDINATOR';
SELECT expect_reject('cross_programme_review_guard_tg: the coordinator does not review',
  $$INSERT INTO cross_programme_review (application_id, outcome, reviewed_by) VALUES (721, 'NO_OVERLAP', 'koordinator')$$);
SET app.actor_role = 'SP_COUNCIL';
SELECT expect_reject('cross_programme_review_guard_tg: nothing to review without a subject from another programme',
  $$INSERT INTO cross_programme_review (application_id, outcome, reviewed_by) VALUES (722, 'NO_OVERLAP', 'sovet')$$);

-- If the university binds the совет to a programme (V36 is one row of data), the guard follows.
UPDATE actor_role SET programme_scoped = TRUE WHERE code = 'SP_COUNCIL';
INSERT INTO app_user (username, password_hash, full_name, email, role, active)
VALUES ('sovet72', 'x', 'Совет', 'sovet72@e.mk', 'SP_COUNCIL', TRUE);
SELECT expect_reject('cross_programme_review_guard_tg: a совет of another programme',
  $$INSERT INTO cross_programme_review (application_id, outcome, reviewed_by) VALUES (721, 'NO_OVERLAP', 'sovet72')$$);
UPDATE actor_role SET programme_scoped = FALSE WHERE code = 'SP_COUNCIL';

\echo ''
\echo '=================== the columns ==================='
SELECT expect_reject('cross_programme_review_outcome_ck: an unknown outcome',
  $$INSERT INTO cross_programme_review (application_id, outcome, reviewed_by) VALUES (721, 'MAYBE', 'sovet')$$);
SELECT expect_reject('cross_programme_review_measures_ck: measures without saying which',
  $$INSERT INTO cross_programme_review (application_id, outcome, note, reviewed_by) VALUES (721, 'MEASURES', '  ', 'sovet')$$);
SELECT expect_reject('cross_programme_review_application_fk: an unknown application',
  $$INSERT INTO cross_programme_review (application_id, outcome, reviewed_by) VALUES (999999, 'NO_OVERLAP', 'sovet')$$);

\echo ''
\echo '=================== cross_programme_review_snapshot_tg: what was reviewed ==================='
SELECT expect_accept('the совет records its measures',
  $$INSERT INTO cross_programme_review (id, application_id, outcome, note, reviewed_by)
    VALUES (72001, 721, 'MEASURES', 'Наставникот ги усогласува содржините.', 'sovet')$$);
SELECT expect_true('cross_programme_review_snapshot_tg: every elective is in it, the mandatory subject is not',
  (SELECT array_agg(course_id ORDER BY course_id) = ARRAY[7201, 7202, 7203]::bigint[]
     FROM cross_programme_review_course WHERE review_id = 72001));
SELECT expect_true('the case is closed',
  NOT EXISTS (SELECT 1 FROM selection_needing_council_review WHERE application_id = 721));
SELECT expect_reject('cross_programme_review_guard_tg: the same choice is not reviewed twice',
  $$INSERT INTO cross_programme_review (application_id, outcome, reviewed_by) VALUES (721, 'NO_OVERLAP', 'sovet')$$);

\echo ''
\echo '=================== a review stays as recorded ==================='
SELECT expect_reject('cross_programme_review_guard_tg: not rewritten',
  $$UPDATE cross_programme_review SET outcome = 'NO_OVERLAP' WHERE id = 72001$$);
SELECT expect_reject('cross_programme_review_guard_tg: not deleted',
  $$DELETE FROM cross_programme_review WHERE id = 72001$$);
SELECT expect_reject('cross_programme_review_course_guard_tg: no subject is added to it by hand',
  $$INSERT INTO cross_programme_review_course (review_id, course_id) VALUES (72001, 7204)$$);
SELECT expect_reject('cross_programme_review_course_guard_tg: nor taken out',
  $$DELETE FROM cross_programme_review_course WHERE review_id = 72001$$);
SELECT expect_reject('cross_programme_review_application_fk: the application of a review is kept',
  $$DELETE FROM application WHERE id = 721$$);
-- With the guards off, so the foreign keys are what refuses.
ALTER TABLE cross_programme_review_course DISABLE TRIGGER cross_programme_review_course_guard_tg;
SELECT expect_reject('cross_programme_review_course_review_fk: an unknown review',
  $$INSERT INTO cross_programme_review_course (review_id, course_id) VALUES (999999, 7204)$$);
SELECT expect_reject('cross_programme_review_course_course_fk: an unknown subject',
  $$INSERT INTO cross_programme_review_course (review_id, course_id) VALUES (72001, 999999)$$);
ALTER TABLE cross_programme_review_course ENABLE TRIGGER cross_programme_review_course_guard_tg;

\echo ''
\echo '=================== when the choice changes ==================='
SET session_replication_role = replica;
DELETE FROM student_course_enrolment WHERE application_id = 721 AND course_id = 7202;
RESET session_replication_role;
SELECT expect_true('a subject removed leaves the review standing',
  covering_cross_programme_review(721) = 72001);
SET session_replication_role = replica;
INSERT INTO student_course_enrolment (application_id, course_id, semester, academic_year, selected_by)
VALUES (721, 7204, 1, '2097/2098', 'mentor');
RESET session_replication_role;
SELECT expect_true('a new elective, even of the own programme, opens the case again',
  covering_cross_programme_review(721) IS NULL
  AND EXISTS (SELECT 1 FROM selection_needing_council_review WHERE application_id = 721));
SELECT expect_accept('the совет reviews the new choice; the first review is kept',
  $$INSERT INTO cross_programme_review (id, application_id, outcome, reviewed_by) VALUES (72002, 721, 'NO_OVERLAP', 'sovet')$$);
SELECT expect_true('both reviews are there and the newest one covers',
  (SELECT count(*) FROM cross_programme_review WHERE application_id = 721) = 2
  AND covering_cross_programme_review(721) = 72002);
RESET app.actor_role;
