-- Constraint tests for V6__enrollment_and_contract.sql. Fresh DB, V1..V6 applied.
-- Enrollment threads through three guards: V2 (edge+audit), V3 (final consent),
-- V6 (fully-signed contract). The seed builds a FINAL_ACCEPTED application.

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
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
VALUES (1, 'INF', 'Информатика', 'Informatics', 3, 180);
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline, selection_criteria)
VALUES (1, '2098/2099', 'Конкурс', 'Call', 'PUBLISHED', DATE '2098-03-01', DATE '2098-10-01',
        TIMESTAMPTZ '2098-04-30 23:59+02', TIMESTAMPTZ '2098-05-15 12:00+02', TIMESTAMPTZ '2098-05-25 23:59+02',
        TIMESTAMPTZ '2098-06-10 12:00+02', TIMESTAMPTZ '2098-09-15 23:59+02', 'Просек и релевантност на истражувачкиот интерес.');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (1, 1, 1, 10, 60000, 300, 360, 8.00, 'B2');
-- Since V22 the person lives on professor (V23 seeds the catalogue, so id 901 avoids it).
-- V57 seeds the elaborate's mentors (ids 1-46); this script uses its own.
DELETE FROM mentor;
INSERT INTO professor (id, first_name, last_name, email, title) VALUES (901,'Билјана','Тојтовска','b.test@finki.mk','проф. д-р');
INSERT INTO mentor (id, professor_id) VALUES (1, 901);
SELECT setval(pg_get_serial_sequence('mentor','id'), 1);
INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1,1,5);
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship, identity_document_type, identity_document_number)
VALUES (1,'Ана','С','ana@e.mk',DATE '1998-04-12','MK','NATIONAL_ID','120'),
       (2,'Бен','П','ben@e.mk',DATE '1997-01-01','MK','NATIONAL_ID','130');
SELECT setval(pg_get_serial_sequence('candidate','id'), 2);
-- app1: FINAL_ACCEPTED with mentor 1 (insert passes V3 capacity: mentor accredited, slots free)
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
VALUES (1, 1, 1, 'INF-0001', 'FINAL_ACCEPTED', TIMESTAMPTZ '2098-04-20 10:00+02', 1);
-- app2: a plain DRAFT (for the "contract only for accepted" test)
INSERT INTO application (id, candidate_id, call_study_program_id, status) VALUES (2, 2, 1, 'DRAFT');
SELECT setval(pg_get_serial_sequence('application','id'), 2);
-- final mentor consent for app1 (V3 gate for ENROLLED)
INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (1, 1, 'FINAL', TRUE);

\echo ''
\echo '=================== a contract is only for an accepted application ==================='
SELECT expect_reject('generate a contract for a DRAFT application rejected (Art 32)',
  $$INSERT INTO study_contract (application_id, contract_number) VALUES (2, 'C-DRAFT')$$);
SELECT expect_accept('generate a contract for the FINAL_ACCEPTED application accepted',
  $$INSERT INTO study_contract (application_id, contract_number) VALUES (1, 'C-2098-0001')$$);
SELECT expect_reject('a second contract for the same application rejected (1:1)',
  $$INSERT INTO study_contract (application_id, contract_number) VALUES (1, 'C-2098-0002')$$);

\echo ''
\echo '=================== enrollment needs all three signatures (Art 32(2)) ==================='
SET app.actor_role='CANDIDATE'; SET app.actor_user='ana';
-- no signatures yet
SELECT expect_reject('enrol with an unsigned contract rejected',
  $$UPDATE application SET status='ENROLLED' WHERE id=1$$);
-- student + head only (2 of 3)
INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by)
  SELECT id, 'STUDENT', 'ana' FROM study_contract WHERE application_id=1;
INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by)
  SELECT id, 'HEAD', 'rakovoditel' FROM study_contract WHERE application_id=1;
SELECT expect_reject('enrol with only 2 of 3 signatures rejected',
  $$UPDATE application SET status='ENROLLED' WHERE id=1$$);
SELECT expect_reject('an unknown signatory role rejected',
  $$INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by)
    SELECT id, 'RECTOR', 'x' FROM study_contract WHERE application_id=1$$);
SELECT expect_reject('a duplicate signatory role rejected',
  $$INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by)
    SELECT id, 'HEAD', 'again' FROM study_contract WHERE application_id=1$$);
-- Art. 32(2), V42: a DEAN signature is the dean's own, so its signer is a DEAN account.
INSERT INTO app_user (username, password_hash, full_name, email, role, active)
VALUES ('dekan', 'x', 'Декан', 'dekan@e.mk', 'DEAN', TRUE);
-- add the dean -> 3 of 3
INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by)
  SELECT id, 'DEAN', 'dekan' FROM study_contract WHERE application_id=1;
-- Enrollment opens the досие in the same transaction: V6's guard 3 wants ENROLLED before the
-- INSERT, and V38 wants the досие there by COMMIT.
SELECT expect_accept('enrol with all three signatures, opening the досие, succeeds',
  $$UPDATE application SET status='ENROLLED' WHERE id=1;
    INSERT INTO doctoral_student (application_id, matriculation_number) VALUES (1, 'M-2098-0001')$$);
-- the enrollment was audited (V2)
SELECT CASE WHEN EXISTS(SELECT 1 FROM application_status_change WHERE application_id=1 AND to_status='ENROLLED')
            THEN 'PASS   enrollment audited' ELSE 'FAIL   enrollment not audited' END;

\echo ''
\echo '=================== the student dossier (студентско досие) ==================='
SELECT expect_reject('open a dossier for a non-ENROLLED application rejected',
  $$INSERT INTO doctoral_student (application_id, matriculation_number) VALUES (2, 'M-0002')$$);
SELECT CASE WHEN EXISTS(SELECT 1 FROM doctoral_student WHERE application_id=1 AND matriculation_number='M-2098-0001')
            THEN 'PASS   the ENROLLED application has its dossier' ELSE 'FAIL   no dossier for the ENROLLED application' END;
SELECT expect_reject('duplicate matriculation number rejected',
  $$INSERT INTO doctoral_student (application_id, matriculation_number) VALUES (1, 'M-2098-0001')$$);
SELECT expect_reject('duplicate dossier for the same application rejected (1:1)',
  $$INSERT INTO doctoral_student (application_id, matriculation_number) VALUES (1, 'M-2098-9999')$$);

\echo ''
\echo '=================== the dossier links programme, mentor, конкурс (spec) ==================='
SELECT matriculation_number, academic_status, study_program_name, mentor_id, academic_year
FROM doctoral_student_full WHERE application_id = 1;
