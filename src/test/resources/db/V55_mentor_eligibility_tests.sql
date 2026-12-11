-- Tests for V55__mentor_eligibility.sql (RC.18). Run by SqlScriptTest on a fresh, fully
-- migrated database.
--
-- Art. 45(1): a mentor is a редовен or вонреден професор, or a редовен професор во пензија.
-- Art. 45(2): accredited by the Одбор за акредитација (the elaborate's Табела 8.1).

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

\echo ''
\echo '=================== the seed: Табела 8.1 ==================='
SELECT expect_true('46 accredited mentors, all active',
  (SELECT count(*) = 46 AND bool_and(active) FROM mentor));
SELECT expect_true('every one has a rank Art. 45(1) allows',
  (SELECT bool_and(p.academic_rank = 'FULL' OR (p.academic_rank = 'ASSOCIATE' AND NOT p.retired))
     FROM mentor m JOIN professor p ON p.id = m.professor_id));
SELECT expect_true('five are редовен професор во пензија',
  (SELECT count(*) = 5 FROM mentor m JOIN professor p ON p.id = m.professor_id WHERE p.retired));
SELECT expect_true('nine have no decision number in the table, and are kept with none',
  (SELECT count(*) = 9 FROM mentor WHERE accreditation_decision_no IS NULL));
SELECT expect_true('Илиевска, Рибарски and Китановски, absent from Табела 7.1, are added once',
  (SELECT count(*) = 3 FROM professor
    WHERE (first_name, last_name) IN (('Наташа','Илиевска'), ('Панче','Рибарски'), ('Иван','Китановски'))));

-- These checks use their own mentors.
DELETE FROM mentor;

INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
VALUES (1, 'INF', 'Информатика', 'Informatics', 3, 180);
INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date,
                  enrollment_deadline)
VALUES (1, '2098/2099', 'Конкурс', 'Call', 'DRAFT', DATE '2098-10-01',
        TIMESTAMPTZ '2098-04-30 23:59+02', TIMESTAMPTZ '2098-05-15 12:00+02',
        TIMESTAMPTZ '2098-05-25 23:59+02', TIMESTAMPTZ '2098-06-10 12:00+02',
        TIMESTAMPTZ '2098-09-15 23:59+02');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (1, 1, 1, 10, 60000, 300, 360, 8.00, 'B2');

INSERT INTO professor (id, first_name, last_name, academic_rank, retired) VALUES
  (901, 'Редовен',  'Вработен', 'FULL',      FALSE),
  (902, 'Редовен',  'Пензија',  'FULL',      TRUE),
  (903, 'Вонреден', 'Вработен', 'ASSOCIATE', FALSE),
  (904, 'Вонреден', 'Пензија',  'ASSOCIATE', TRUE),
  (905, 'Доцент',   'Вработен', 'ASSISTANT', FALSE),
  (906, 'Звање',    'Незнаено', NULL,        FALSE);
INSERT INTO mentor (id, professor_id) VALUES (1,901), (2,902), (3,903), (4,904), (5,905), (6,906);

\echo ''
\echo '=================== the rank (professor_academic_rank_ck) ==================='
SELECT expect_reject('professor_academic_rank_ck: only редовен, вонреден or доцент',
  $$UPDATE professor SET academic_rank = 'LECTOR' WHERE id = 906$$);
SELECT expect_accept('professor_academic_rank_ck: NULL, the rank not recorded',
  $$UPDATE professor SET academic_rank = NULL WHERE id = 906$$);

\echo ''
\echo '=================== the Одбор''s decision (mentor_accreditation_decision_ck) ==================='
SELECT expect_reject('mentor_accreditation_decision_ck: a number without its date',
  $$UPDATE mentor SET accreditation_decision_no = '07-438/3' WHERE id = 1$$);
SELECT expect_reject('mentor_accreditation_decision_ck: a date without its number',
  $$UPDATE mentor SET accreditation_decision_date = DATE '2011-12-12' WHERE id = 1$$);
SELECT expect_accept('mentor_accreditation_decision_ck: both',
  $$UPDATE mentor SET accreditation_decision_no = '07-438/3', accreditation_decision_date = DATE '2011-12-12' WHERE id = 1$$);

\echo ''
\echo '=================== who may be on a конкурс''s list (call_study_program_mentor_eligibility_tg) ==================='
SELECT expect_accept('call_study_program_mentor_eligibility_tg: a редовен професор',
  $$INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1, 1, 3)$$);
SELECT expect_accept('call_study_program_mentor_eligibility_tg: a редовен професор во пензија',
  $$INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1, 2, 3)$$);
SELECT expect_accept('call_study_program_mentor_eligibility_tg: a вонреден професор',
  $$INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1, 3, 3)$$);
SELECT expect_reject('call_study_program_mentor_eligibility_tg: not a вонреден професор во пензија',
  $$INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1, 4, 3)$$);
SELECT expect_reject('call_study_program_mentor_eligibility_tg: not a доцент',
  $$INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1, 5, 3)$$);
SELECT expect_accept('call_study_program_mentor_eligibility_tg: a rank not recorded is let through (open question)',
  $$INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1, 6, 3)$$);
SELECT expect_reject('call_study_program_mentor_eligibility_tg: nor by moving a row onto a доцент',
  $$UPDATE call_study_program_mentor SET mentor_id = 5 WHERE mentor_id = 1$$);
SELECT expect_accept('call_study_program_mentor_eligibility_tg: changing the places of a listed mentor still works',
  $$UPDATE call_study_program_mentor SET slots = 2 WHERE mentor_id = 1$$);
