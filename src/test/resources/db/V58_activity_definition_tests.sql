-- Tests for V58__activity_definition.sql (A42.1a). Run by SqlScriptTest on a fresh, fully
-- migrated database.
--
-- Art. 42(1)-(4): five obligations per programme, 18 ЕКТС in all.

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

INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
VALUES (581, 'T58', 'Тест', 'Test', 3, 180);

\echo ''
\echo '=================== study_program_activity_defaults_tg: the Art. 42 defaults ==================='
SELECT expect_true('study_program_activity_defaults_tg: a new programme gets five obligations',
  (SELECT count(*) = 5 FROM activity_definition WHERE study_program_id = 581));
SELECT expect_true('Art. 42(1): they are worth 18 ЕКТС together',
  (SELECT sum(ects) = 18 FROM activity_definition WHERE study_program_id = 581));
SELECT expect_true('Art. 42(2): seminars in semesters III and V, over 5 and over 10 pages',
  (SELECT array_agg(semester || ':' || min_pages ORDER BY semester) = ARRAY['3:5', '5:10']
     FROM activity_definition WHERE study_program_id = 581 AND kind = 'SEMINAR'));
SELECT expect_true('Art. 42(4): conferences in semesters II, IV and VI, 7 days notice',
  (SELECT array_agg(semester ORDER BY semester) = ARRAY[2, 4, 6]::smallint[] AND bool_and(notice_days_min = 7)
     FROM activity_definition WHERE study_program_id = 581 AND kind = 'CONFERENCE'));
SELECT expect_true('Art. 42(4): КОНФ-2 needs СЕМ-1 and КОНФ-3 needs СЕМ-2',
  (SELECT array_agg(d.code || '>' || p.code ORDER BY d.semester) = ARRAY['КОНФ-2>СЕМ-1', 'КОНФ-3>СЕМ-2']
     FROM activity_definition d JOIN activity_definition p ON p.id = d.prerequisite_definition_id
    WHERE d.study_program_id = 581));

\echo ''
\echo '=================== constraints ==================='
SELECT expect_reject('activity_definition_kind_ck: an unknown kind',
  $$INSERT INTO activity_definition (study_program_id, kind, ordinal, code, semester, ects)
    VALUES (581, 'WORKSHOP', 9, 'X', 1, 1)$$);
SELECT expect_reject('activity_definition_ordinal_ck: ordinal 0',
  $$INSERT INTO activity_definition (study_program_id, kind, ordinal, code, semester, ects, notice_days_min)
    VALUES (581, 'CONFERENCE', 0, 'X', 1, 1, 7)$$);
SELECT expect_reject('activity_definition_semester_ck: semester 7',
  $$UPDATE activity_definition SET semester = 7 WHERE study_program_id = 581 AND code = 'КОНФ-3'$$);
SELECT expect_reject('activity_definition_ects_ck: zero ЕКТС',
  $$UPDATE activity_definition SET ects = 0 WHERE study_program_id = 581 AND code = 'КОНФ-1'$$);
SELECT expect_reject('activity_definition_pages_ck: a seminar without a page floor',
  $$UPDATE activity_definition SET min_pages = NULL WHERE study_program_id = 581 AND code = 'СЕМ-1'$$);
SELECT expect_reject('activity_definition_pages_ck: a conference with a page floor',
  $$UPDATE activity_definition SET min_pages = 3 WHERE study_program_id = 581 AND code = 'КОНФ-1'$$);
SELECT expect_reject('activity_definition_notice_ck: a seminar with a publication notice',
  $$UPDATE activity_definition SET notice_days_min = 7 WHERE study_program_id = 581 AND code = 'СЕМ-1'$$);
SELECT expect_reject('activity_definition_notice_ck: a negative notice',
  $$UPDATE activity_definition SET notice_days_min = -1 WHERE study_program_id = 581 AND code = 'КОНФ-1'$$);
SELECT expect_reject('activity_definition_minutes_ck: a zero-minute presentation',
  $$UPDATE activity_definition SET presentation_minutes = 0 WHERE study_program_id = 581 AND code = 'КОНФ-1'$$);
SELECT expect_reject('activity_definition_no_self_ck: its own prerequisite',
  $$UPDATE activity_definition SET prerequisite_definition_id = id WHERE study_program_id = 581 AND code = 'СЕМ-2'$$);
SELECT expect_reject('activity_definition_ordinal_uq: two КОНФ number 1',
  $$INSERT INTO activity_definition (study_program_id, kind, ordinal, code, semester, ects, notice_days_min)
    VALUES (581, 'CONFERENCE', 1, 'КОНФ-1b', 1, 1, 7)$$);
SELECT expect_reject('activity_definition_code_uq: the same code twice',
  $$INSERT INTO activity_definition (study_program_id, kind, ordinal, code, semester, ects, notice_days_min)
    VALUES (581, 'CONFERENCE', 4, 'КОНФ-1', 1, 1, 7)$$);
SELECT expect_reject('activity_definition_semester_uq: two obligations in one semester',
  $$INSERT INTO activity_definition (study_program_id, kind, ordinal, code, semester, ects, notice_days_min)
    VALUES (581, 'CONFERENCE', 4, 'КОНФ-4', 2, 1, 7)$$);
SELECT expect_reject('activity_definition_program_fk: an unknown programme',
  $$INSERT INTO activity_definition (study_program_id, kind, ordinal, code, semester, ects, notice_days_min)
    VALUES (999999, 'CONFERENCE', 1, 'X', 1, 1, 7)$$);
SELECT expect_reject('activity_definition_prerequisite_fk: an unknown prerequisite',
  $$UPDATE activity_definition SET prerequisite_definition_id = 999999 WHERE study_program_id = 581 AND code = 'КОНФ-1'$$);

\echo ''
\echo '=================== activity_definition_prerequisite_tg ==================='
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
VALUES (582, 'T58b', 'Тест 2', 'Test 2', 3, 180);
SELECT expect_reject('activity_definition_prerequisite_tg: a prerequisite from another programme',
  $$UPDATE activity_definition SET prerequisite_definition_id =
        (SELECT id FROM activity_definition WHERE study_program_id = 582 AND code = 'СЕМ-1')
     WHERE study_program_id = 581 AND code = 'КОНФ-2'$$);
SELECT expect_reject('activity_definition_prerequisite_tg: a later obligation as prerequisite',
  $$UPDATE activity_definition SET prerequisite_definition_id =
        (SELECT id FROM activity_definition WHERE study_program_id = 581 AND code = 'СЕМ-2')
     WHERE study_program_id = 581 AND code = 'КОНФ-2'$$);
SELECT expect_accept('activity_definition_prerequisite_tg: an earlier one of the same programme',
  $$UPDATE activity_definition SET prerequisite_definition_id =
        (SELECT id FROM activity_definition WHERE study_program_id = 581 AND code = 'КОНФ-1')
     WHERE study_program_id = 581 AND code = 'СЕМ-1'$$);

\echo ''
\echo '=================== a programme deleted takes its obligations with it ==================='
DELETE FROM study_program WHERE id = 582;
SELECT expect_true('activity_definition_program_fk: ON DELETE CASCADE',
  (SELECT count(*) = 0 FROM activity_definition WHERE study_program_id = 582));
