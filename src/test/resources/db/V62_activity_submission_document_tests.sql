-- Tests for V62__activity_submission_document.sql (A42.2c). Run by SqlScriptTest on a fresh,
-- fully migrated database. Dates are in 2098. The fixture is V60's.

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

-- The admission and enrollment gates are not under test: two enrolled students are placed
-- with the triggers off. Everything after RESET runs against the real guards.
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
    (601, 'T60', 'Тест', 'Test', 3, 180),
    (602, 'T60b', 'Друга', 'Other', 3, 180);
SET session_replication_role = replica;
INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on, submission_deadline,
                  preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
VALUES (601, '2097/2098', 'Конкурс', 'Call', 'DRAFT', DATE '2097-10-01', TIMESTAMPTZ '2097-04-30 23:59+02',
        TIMESTAMPTZ '2097-05-15 12:00+02', TIMESTAMPTZ '2097-05-25 23:59+02', TIMESTAMPTZ '2097-06-10 12:00+02',
        TIMESTAMPTZ '2097-09-15 23:59+02');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (601, 601, 601, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship, identity_document_type, identity_document_number)
VALUES (601, 'Марко', 'Н', 'm60@e.mk', DATE '1997-09-03', 'MK', 'NATIONAL_ID', '6001'),
       (602, 'Бојан', 'П', 'b60@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '6002');
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
VALUES (601, 601, 601, 'T60-001', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00+02'),
       (602, 602, 601, 'T60-002', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00+02');
INSERT INTO doctoral_student (id, application_id, matriculation_number) VALUES (601, 601, 'M-T60-1'), (602, 602, 'M-T60-2');
RESET session_replication_role;

INSERT INTO app_user (id, username, password_hash, full_name, email, role, candidate_id, active) VALUES
    (6001, 'stud60',  'x', 'Марко', 'm60@e.mk', 'CANDIDATE', 601, TRUE),
    (6002, 'bojan60', 'x', 'Бојан', 'b60@e.mk', 'CANDIDATE', 602, TRUE);
INSERT INTO app_user (id, username, password_hash, full_name, email, role, active) VALUES
    (6003, 'koord60', 'x', 'Координатор', 'k60@e.mk', 'COORDINATOR', TRUE);
INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by) VALUES (6003, 601, 'test');

CREATE TEMP VIEW d AS SELECT code, id FROM activity_definition WHERE study_program_id = 601;

-- Events: open КОНФ-1, СЕМ-1, КОНФ-2 and a second КОНФ-1, plus one of the other programme.
INSERT INTO activity_event (id, definition_id, academic_year, submission_deadline) VALUES
    (6011, (SELECT id FROM d WHERE code = 'КОНФ-1'), '2098/2099', TIMESTAMPTZ '2098-03-01 23:59+01'),
    (6012, (SELECT id FROM d WHERE code = 'СЕМ-1'),  '2098/2099', TIMESTAMPTZ '2098-03-01 23:59+01'),
    (6013, (SELECT id FROM d WHERE code = 'КОНФ-2'), '2098/2099', TIMESTAMPTZ '2098-03-01 23:59+01'),
    (6014, (SELECT id FROM d WHERE code = 'КОНФ-1'), '2099/2100', TIMESTAMPTZ '2099-03-01 23:59+01'),
    (6015, (SELECT id FROM activity_definition WHERE study_program_id = 602 AND code = 'КОНФ-1'), '2098/2099',
           TIMESTAMPTZ '2098-03-01 23:59+01');
SET app.actor_role = 'SP_COUNCIL';
SET app.actor_user = 'koord60';
UPDATE activity_event SET status = 'OPEN' WHERE id IN (6011, 6012, 6013, 6014, 6015);


SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'stud60';
INSERT INTO activity_submission (id, doctoral_student_id, event_id, title) VALUES (6201, 601, 6011, 'КОНФ-1');
INSERT INTO activity_submission (id, doctoral_student_id, event_id, title, page_count) VALUES (6202, 601, 6012, 'СЕМ-1', 8);

\echo ''
\echo '=================== activity_submission_document_tg: versions ==================='
SELECT expect_accept('activity_submission_document_tg: the first O11-ГК',
  $$INSERT INTO activity_submission_document (submission_id, document_type, file_name, content_type, storage_ref, uploaded_by)
    VALUES (6201, 'O11_GK', 'o11.pdf', 'application/pdf', 'ref-1', 'stud60')$$);
SELECT expect_accept('activity_submission_document_tg: a corrected O11-ГК',
  $$INSERT INTO activity_submission_document (submission_id, document_type, file_name, content_type, storage_ref, uploaded_by)
    VALUES (6201, 'O11_GK', 'o11-v2.pdf', 'application/pdf', 'ref-2', 'stud60')$$);
SELECT expect_true('activity_submission_document_tg: numbered 1 and 2, both kept',
  (SELECT array_agg(version ORDER BY version) = ARRAY[1, 2]::smallint[]
     FROM activity_submission_document WHERE submission_id = 6201 AND document_type = 'O11_GK'));
SELECT expect_reject('activity_submission_document_tg: a version is not changed',
  $$UPDATE activity_submission_document SET file_name = 'x.pdf' WHERE submission_id = 6201 AND version = 1$$);
SELECT expect_reject('activity_submission_document_tg: nor removed',
  $$DELETE FROM activity_submission_document WHERE submission_id = 6201 AND version = 1$$);
SELECT expect_reject('activity_submission_document_tg: a seminar form on a conference',
  $$INSERT INTO activity_submission_document (submission_id, document_type, file_name, content_type, storage_ref, uploaded_by)
    VALUES (6201, 'O9_PDS', 'o9.pdf', 'application/pdf', 'ref-3', 'stud60')$$);
SELECT expect_accept('activity_submission_document_tg: the seminar paper on a seminar',
  $$INSERT INTO activity_submission_document (submission_id, document_type, file_name, content_type, storage_ref, uploaded_by)
    VALUES (6202, 'SEMINAR_PAPER', 'paper.pdf', 'application/pdf', 'ref-4', 'stud60')$$);
UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6201;
SELECT expect_reject('activity_submission_document_tg: nothing is added once submitted',
  $$INSERT INTO activity_submission_document (submission_id, document_type, file_name, content_type, storage_ref, uploaded_by)
    VALUES (6201, 'PRESENTATION', 'p.pdf', 'application/pdf', 'ref-5', 'stud60')$$);

\echo ''
\echo '=================== constraints ==================='
SELECT expect_reject('activity_document_format_fk: a format that is not allowed',
  $$INSERT INTO activity_submission_document (submission_id, document_type, file_name, content_type, storage_ref, uploaded_by)
    VALUES (6202, 'O9_PDS', 'x.exe', 'application/x-msdownload', 'ref-6', 'stud60')$$);
SELECT expect_reject('activity_document_type_fk: an unknown type',
  $$INSERT INTO activity_submission_document (submission_id, document_type, file_name, content_type, storage_ref, uploaded_by)
    VALUES (6202, 'NOPE', 'x.pdf', 'application/pdf', 'ref-7', 'stud60')$$);
SELECT expect_reject('activity_document_submission_fk: an unknown submission',
  $$INSERT INTO activity_submission_document (submission_id, document_type, file_name, content_type, storage_ref, uploaded_by)
    VALUES (999999, 'O9_PDS', 'x.pdf', 'application/pdf', 'ref-8', 'stud60')$$);
SELECT expect_reject('activity_document_size_ck: a negative size',
  $$INSERT INTO activity_submission_document (submission_id, document_type, file_name, content_type, storage_ref, uploaded_by, size_bytes)
    VALUES (6202, 'O9_PDS', 'x.pdf', 'application/pdf', 'ref-9', 'stud60', -1)$$);
-- version is assigned by the trigger; the two checks below are reached only with it off.
SET session_replication_role = replica;
SELECT expect_reject('activity_document_version_ck: version 0',
  $$INSERT INTO activity_submission_document (submission_id, document_type, version, file_name, content_type, storage_ref, uploaded_by)
    VALUES (6202, 'O9_PDS', 0, 'x.pdf', 'application/pdf', 'ref-10', 'stud60')$$);
SELECT expect_reject('activity_document_version_uq: the same version twice',
  $$INSERT INTO activity_submission_document (submission_id, document_type, version, file_name, content_type, storage_ref, uploaded_by)
    VALUES (6202, 'SEMINAR_PAPER', 1, 'again.pdf', 'application/pdf', 'ref-11', 'stud60')$$);
RESET session_replication_role;
SELECT expect_reject('activity_document_type_kind_ck: an unknown kind',
  $$INSERT INTO activity_document_type (code, kind, sort_order, description) VALUES ('X', 'WORKSHOP', 99, 'x')$$);
SELECT expect_reject('activity_document_type_sort_uq: two types in one place',
  $$INSERT INTO activity_document_type (code, sort_order, description) VALUES ('X', 1, 'x')$$);
