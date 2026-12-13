-- Constraint tests for V5__documents.sql. Fresh DB, V1..V5 applied.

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

-- Rejected, and by the rule whose message contains p_msg: proves which trigger refused it.
CREATE OR REPLACE FUNCTION expect_reject_msg(p_label text, p_msg text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
    BEGIN EXECUTE p_sql; EXCEPTION WHEN others THEN
        IF SQLERRM LIKE '%' || p_msg || '%' THEN RETURN 'PASS   ' || p_label; END IF;
        RETURN 'FAIL   ' || p_label || '   <-- rejected for another reason (' || SQLERRM || ')'; END;
    RETURN 'FAIL   ' || p_label || '   <-- ACCEPTED but must be REJECTED';
END; $$;

-- ---------------------------------------------------------------- seed
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
VALUES (1, 'INF', 'Информатика', 'Informatics', 3, 180);
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline, selection_criteria)
VALUES (1, '2026/2027', 'Конкурс', 'Call', 'PUBLISHED', DATE '2026-03-01', DATE '2026-10-01',
        TIMESTAMPTZ '2026-04-30 23:59+02', TIMESTAMPTZ '2026-05-15 12:00+02', TIMESTAMPTZ '2026-05-25 23:59+02',
        TIMESTAMPTZ '2026-06-10 12:00+02', TIMESTAMPTZ '2026-09-15 23:59+02', 'Просек и релевантност на истражувачкиот интерес.');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (1, 1, 1, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
VALUES (1, 'Ана', 'Стојанова', 'ana@example.mk', DATE '1998-04-12', 'MK', 'NATIONAL_ID', '1204998455012');

-- configure the mandatory required-document list (the spec minimal list, minus mentor consent)
INSERT INTO call_study_program_required_document (call_study_program_id, document_type_code, mandatory)
VALUES (1,'APPLICATION_FORM',TRUE),(1,'DIPLOMA',TRUE),(1,'ECTS_PROOF',TRUE),
       (1,'TRANSCRIPT',TRUE),(1,'ENGLISH_PROOF',TRUE),(1,'CV',TRUE);

-- a DRAFT application (no code, no submitted_at — V1 shape)
INSERT INTO application (id, candidate_id, call_study_program_id, status)
VALUES (1, 1, 1, 'DRAFT');
SELECT setval(pg_get_serial_sequence('application','id'), 1);

\echo ''
\echo '=================== attaching documents ==================='
SELECT expect_reject('attach in a disallowed format rejected (Art 25 дозволен формат)',
  $$INSERT INTO application_document (application_id, document_type_code, file_name, content_type, storage_ref)
    VALUES (1,'CV','cv.exe','application/x-msdownload','s3://x/cv.exe')$$);
SELECT expect_reject('attach an unknown document type rejected',
  $$INSERT INTO application_document (application_id, document_type_code, file_name, content_type, storage_ref)
    VALUES (1,'BOOTCAMP_CERT','x.pdf','application/pdf','s3://x/x.pdf')$$);
SELECT expect_accept('attach a PDF of a known type accepted',
  $$INSERT INTO application_document (application_id, document_type_code, file_name, content_type, storage_ref)
    VALUES (1,'APPLICATION_FORM','form.pdf','application/pdf','s3://x/form.pdf')$$);

\echo ''
\echo '=================== completeness at submission (Art 25) ==================='
-- only APPLICATION_FORM attached so far; five mandatory docs still missing
SET app.actor_role='CANDIDATE'; SET app.actor_user='ana';
SELECT expect_reject_msg('application_zdocument_completeness_tg: submit with mandatory documents missing is blocked, naming each',
  'mandatory documents missing: CV, DIPLOMA, ECTS_PROOF, ENGLISH_PROOF, TRANSCRIPT',
  $$UPDATE application SET status='SUBMITTED', application_code='INF-0001', submitted_at=TIMESTAMPTZ '2026-04-20 10:00+02' WHERE id=1$$);

-- attach the rest (two DIPLOMA rows to show multiple-per-type is fine)
INSERT INTO application_document (application_id, document_type_code, file_name, content_type, storage_ref) VALUES
  (1,'DIPLOMA','ba.pdf','application/pdf','s3://x/ba.pdf'),
  (1,'DIPLOMA','ma.jpg','image/jpeg','s3://x/ma.jpg'),
  (1,'ECTS_PROOF','ects.pdf','application/pdf','s3://x/ects.pdf'),
  (1,'TRANSCRIPT','tr.pdf','application/pdf','s3://x/tr.pdf'),
  (1,'ENGLISH_PROOF','b2.png','image/png','s3://x/b2.png'),
  (1,'CV','cv.pdf','application/pdf','s3://x/cv.pdf');

-- A non-mandatory type that is not attached does not block (rd.mandatory).
INSERT INTO call_study_program_required_document (call_study_program_id, document_type_code, mandatory)
VALUES (1, 'MENTOR_CONSENT', FALSE);

SELECT expect_accept('application_zdocument_completeness_tg: submit once all mandatory documents are attached succeeds',
  $$UPDATE application SET status='SUBMITTED', application_code='INF-0001', submitted_at=TIMESTAMPTZ '2026-04-20 10:00+02' WHERE id=1$$);

-- the submission was audited (V2) and the app is now SUBMITTED
SELECT CASE WHEN (SELECT status FROM application WHERE id=1)='SUBMITTED'
             AND EXISTS(SELECT 1 FROM application_status_change WHERE application_id=1 AND to_status='SUBMITTED')
            THEN 'PASS   submission recorded and audited'
            ELSE 'FAIL   submission state/audit wrong' END;

-- The rule is checked when the status changes, not on every later edit.
DELETE FROM application_document WHERE application_id = 1 AND document_type_code = 'CV';
SELECT expect_accept('application_zdocument_completeness_tg: an update that keeps the status is not re-checked',
  $$UPDATE application SET research_interest = 'Обработка на природни јазици' WHERE id = 1$$);

\echo ''
\echo '=================== required-document config constraints ==================='
SELECT expect_reject('duplicate required-doc type per programme rejected',
  $$INSERT INTO call_study_program_required_document (call_study_program_id, document_type_code) VALUES (1,'CV')$$);
SELECT expect_reject('required-doc of an unknown type rejected',
  $$INSERT INTO call_study_program_required_document (call_study_program_id, document_type_code) VALUES (1,'BOOTCAMP')$$);

\echo ''
\echo '=================== an unconfigured programme requires nothing ==================='
-- a second programme/csp with no required-doc rows: an application there may submit with no docs
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES (2,'KNI','КНИ','CS',3,180);
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (2, 1, 2, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship, identity_document_type, identity_document_number)
VALUES (2,'B','P','b@e.mk',DATE '1997-01-01','MK','NATIONAL_ID','777');
INSERT INTO application (id, candidate_id, call_study_program_id, status) VALUES (2,2,2,'DRAFT');
SELECT setval(pg_get_serial_sequence('application','id'), 2);
SET app.actor_role='CANDIDATE'; SET app.actor_user='b';
SELECT expect_accept('submit on a programme with no required-doc config succeeds',
  $$UPDATE application SET status='SUBMITTED', application_code='KNI-0001', submitted_at=TIMESTAMPTZ '2026-04-20 10:00+02' WHERE id=2$$);

\echo ''
\echo '=================== documents on the application ==================='
SELECT document_type_code, count(*) FROM application_document WHERE application_id=1
GROUP BY document_type_code ORDER BY 1;
