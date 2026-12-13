-- Tests for V64__mentor_places_per_konkurs.sql (RC.20). Run by SqlScriptTest on a fresh, fully
-- migrated database.
--
-- Art. 20(3): the free places are the mentor's, so they are counted across the конкурс.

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
    (641, 'T64a', 'Прва', 'First', 3, 180), (642, 'T64b', 'Втора', 'Second', 3, 180);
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
INSERT INTO professor (id, first_name, last_name, email) VALUES (964, 'Ментор', 'Тест', 'm64@e.mk');
INSERT INTO mentor (id, professor_id) VALUES (964, 964);
INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES
    (6411, 964, 1), (6412, 964, 1), (6421, 964, 1);
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship, identity_document_type, identity_document_number)
SELECT 640 + g, 'Cand' || g, 'T64', 'c64-' || g || '@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '64' || g
  FROM generate_series(1, 3) g;

\echo ''
\echo '=================== application_zcapacity_guard: places per mentor per конкурс (RC.20) ==================='
SELECT expect_accept('application_zcapacity_guard: the mentor''s one place, on the first programme',
  $$INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
    VALUES (6401, 641, 6411, 'T64-1', 'FINAL_ACCEPTED', TIMESTAMPTZ '2098-04-20 10:00+02', 964)$$);
SELECT expect_true('mentor_places_taken: counts the first programme''s student on the second',
  mentor_places_taken(6412, 964, NULL) = 1);
SELECT expect_reject('application_zcapacity_guard: no second student through the other programme',
  $$INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
    VALUES (6402, 642, 6412, 'T64-2', 'FINAL_ACCEPTED', TIMESTAMPTZ '2098-04-20 10:00+02', 964)$$);
SELECT expect_accept('application_zcapacity_guard: another конкурс counts on its own',
  $$INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
    VALUES (6403, 643, 6421, 'T64-3', 'FINAL_ACCEPTED', TIMESTAMPTZ '2099-04-20 10:00+02', 964)$$);
