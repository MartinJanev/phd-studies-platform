-- Tests for V75__student_status_follow_up.sql (RC.15). Run by SqlScriptTest on a fresh, fully
-- migrated database.
--
-- Art. 86(2): when a student's status ends, the mentor's place is free again. Art. 78(3): a
-- мирување may say until when it was granted.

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

CREATE OR REPLACE FUNCTION expect_true(p_label text, p_ok boolean)
RETURNS text LANGUAGE sql AS $$
    SELECT CASE WHEN p_ok THEN 'PASS   ' ELSE 'FAIL   ' END || p_label;
$$;


-- One конкурс with two programmes, a mentor accredited on both with 1 place each, and a
-- second конкурс where the same mentor has a place of their own.
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
    (641, 'T75a', 'Прва', 'First', 3, 180), (642, 'T75b', 'Втора', 'Second', 3, 180);
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline, selection_criteria)
VALUES (641, '2098/2099', 'Конкурс', 'Call', 'PUBLISHED', DATE '2098-03-01', DATE '2098-10-01',
        TIMESTAMPTZ '2098-04-30 23:59+02', TIMESTAMPTZ '2098-05-15 12:00+02', TIMESTAMPTZ '2098-05-25 23:59+02',
        TIMESTAMPTZ '2098-06-10 12:00+02', TIMESTAMPTZ '2098-09-15 23:59+02', 'Просек.'),
       (642, '2099/2100', 'Конкурс', 'Call', 'PUBLISHED', DATE '2099-03-01', DATE '2099-10-01',
        TIMESTAMPTZ '2099-04-30 23:59+02', TIMESTAMPTZ '2099-05-15 12:00+02', TIMESTAMPTZ '2099-05-25 23:59+02',
        TIMESTAMPTZ '2099-06-10 12:00+02', TIMESTAMPTZ '2099-09-15 23:59+02', 'Просек.');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (6411, 641, 641, 5, 60000, 300, 360, 8.00, 'B2'),
       (6412, 641, 642, 5, 60000, 300, 360, 8.00, 'B2'),
       (6421, 642, 641, 5, 60000, 300, 360, 8.00, 'B2');
INSERT INTO professor (id, first_name, last_name, email) VALUES (964, 'Ментор', 'Тест', 'm75@e.mk');
INSERT INTO mentor (id, professor_id) VALUES (964, 964);
INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES
    (6411, 964, 1), (6412, 964, 1), (6421, 964, 1);
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship, identity_document_type, identity_document_number)
SELECT 640 + g, 'Cand' || g, 'T75', 'c75-' || g || '@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '64' || g
  FROM generate_series(1, 3) g;

-- Student 1 enrolled through the first programme. The admission gates are not under test, so the
-- two rows are placed with the triggers off; everything after runs with them on.
SET session_replication_role = replica;
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
VALUES (7501, 641, 6411, 'T75-1', 'ENROLLED', TIMESTAMPTZ '2098-04-20 10:00+02', 964);
INSERT INTO doctoral_student (id, application_id, matriculation_number) VALUES (7501, 7501, 'T75-M-1');
RESET session_replication_role;

\echo ''
\echo '=================== mentor_places_taken: an ended status takes no place (Art. 86(2)) ==================='
SELECT expect_true('a studying student takes the place', mentor_places_taken(6412, 964, NULL) = 1);
SELECT expect_reject('application_zcapacity_guard: so nobody else gets it',
  $$INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
    VALUES (7502, 642, 6412, 'T75-2', 'FINAL_ACCEPTED', TIMESTAMPTZ '2098-04-20 10:00+02', 964)$$);

SET app.actor_role = 'SP_COUNCIL'; SET app.actor_user = 'sovet';
INSERT INTO doctoral_student_hold (id, doctoral_student_id, ground, decision_ref, started_on, expected_end_on)
VALUES (7501, 7501, 'ILLNESS', '02-1', DATE '2099-01-01', DATE '2099-06-30');
UPDATE doctoral_student SET academic_status = 'ON_HOLD' WHERE id = 7501;
SELECT expect_true('a student on hold still takes it (Art. 77(5) needs a decision, RC.16)',
  mentor_places_taken(6412, 964, NULL) = 1);
UPDATE doctoral_student_hold SET ended_on = DATE '2099-07-01' WHERE id = 7501;
UPDATE doctoral_student SET academic_status = 'ENDED', ended_reason = 'NOT_REACTIVATED' WHERE id = 7501;
SELECT expect_true('an ended status frees it', mentor_places_taken(6412, 964, NULL) = 0);
SELECT expect_accept('application_zcapacity_guard: and another student may be taken',
  $$INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
    VALUES (7502, 642, 6412, 'T75-2', 'FINAL_ACCEPTED', TIMESTAMPTZ '2098-04-20 10:00+02', 964)$$);
SELECT expect_reject('application_zcapacity_guard: one place, one student',
  $$INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
    VALUES (7503, 643, 6411, 'T75-3', 'FINAL_ACCEPTED', TIMESTAMPTZ '2098-04-20 10:00+02', 964)$$);

\echo ''
\echo '=================== doctoral_student_hold_expected_ck ==================='
CREATE OR REPLACE FUNCTION rejected_by(p_sql text) RETURNS text LANGUAGE plpgsql AS $$
DECLARE v_con text;
BEGIN
    EXECUTE p_sql;
    RETURN 'nothing';
EXCEPTION WHEN check_violation THEN
    GET STACKED DIAGNOSTICS v_con = CONSTRAINT_NAME;
    RETURN v_con;
END; $$;
SELECT expect_true('doctoral_student_hold_expected_ck: not granted until a day before it starts',
  rejected_by($$UPDATE doctoral_student_hold SET expected_end_on = DATE '2098-12-31' WHERE id = 7501$$)
    = 'doctoral_student_hold_expected_ck');
SELECT expect_accept('a decision may name no date',
  $$UPDATE doctoral_student_hold SET expected_end_on = NULL WHERE id = 7501$$);
RESET app.actor_role; RESET app.actor_user;
