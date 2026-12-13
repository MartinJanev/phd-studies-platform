-- H.3b: the constraints and triggers of V6__enrollment_and_contract.sql that no test named yet,
-- each named by the check that proves it fires. Run by SqlScriptTest on a fresh, fully migrated
-- database.
--
-- Art. 32: a договор only for an accepted candidate, signed by the student, the раководител
-- and the декан before enrollment; enrollment opens the студентско досие. V6_enrollment_tests.sql
-- walks the same path without saying which rule refused each step.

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
-- Professor and mentor 901, clear of the catalogue and of any seeded mentor list.
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
VALUES (901, 'H3B-A', 'Програма А', 'Programme A', 3, 180);
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date,
                  enrollment_deadline, selection_criteria)
VALUES (901, '2098/2099', 'Конкурс', 'Call', 'PUBLISHED', DATE '2098-03-01', DATE '2098-10-01',
        TIMESTAMPTZ '2098-04-30 23:59+02', TIMESTAMPTZ '2098-05-15 12:00+02',
        TIMESTAMPTZ '2098-05-25 23:59+02', TIMESTAMPTZ '2098-06-10 12:00+02',
        TIMESTAMPTZ '2098-09-15 23:59+02', 'Просек.');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (901, 901, 901, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO professor (id, first_name, last_name, email, title)
VALUES (901, 'Ментор', 'Тестовски', 'h3b-mentor@finki.ukim.mk', 'проф. д-р');
INSERT INTO mentor (id, professor_id) VALUES (901, 901);
INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (901, 901, 5);
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
SELECT g, 'C' || g, 'T', 'h3b' || g || '@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', 'H3B' || g
  FROM generate_series(901, 903) g;
-- 901 and 903 are on the конечна листа with the mentor's final consent; 902 is a draft.
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id) VALUES
  (901, 901, 901, 'H3B-0901', 'FINAL_ACCEPTED', TIMESTAMPTZ '2098-04-20 10:00+02', 901),
  (903, 903, 901, 'H3B-0903', 'FINAL_ACCEPTED', TIMESTAMPTZ '2098-04-20 10:00+02', 901);
INSERT INTO application (id, candidate_id, call_study_program_id, status) VALUES (902, 902, 901, 'DRAFT');
INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES
  (901, 901, 'FINAL', TRUE), (903, 901, 'FINAL', TRUE);
INSERT INTO app_user (username, password_hash, full_name, email, role, active)
VALUES ('h3b-dekan', 'x', 'Декан', 'h3b-dekan@e.mk', 'DEAN', TRUE);

\echo ''
\echo '=================== study_contract (Art. 32) ==================='
SELECT expect_rejected_by('a договор is for a candidature that exists',
  'study_contract_application_fk',
  $$INSERT INTO study_contract (application_id, contract_number) VALUES (999999, 'H3B-C-X')$$);
SELECT expect_rejected_by('that is FINAL_ACCEPTED',
  'study_contract_for_accepted_tg',
  $$INSERT INTO study_contract (application_id, contract_number) VALUES (902, 'H3B-C-DRAFT')$$);
SELECT expect_accept('the договор of candidature 901',
  $$INSERT INTO study_contract (id, application_id, contract_number) VALUES (901, 901, 'H3B-C-0001')$$);
SELECT expect_rejected_by('one договор per candidature',
  'study_contract_application_uq',
  $$INSERT INTO study_contract (application_id, contract_number) VALUES (901, 'H3B-C-0002')$$);
SELECT expect_rejected_by('and every договор has its own number',
  'study_contract_number_uq',
  $$INSERT INTO study_contract (application_id, contract_number) VALUES (903, 'H3B-C-0001')$$);

\echo ''
\echo '=================== study_contract_signature (Art. 32(2)) ==================='
SELECT expect_rejected_by('a signature is on a договор that exists',
  'scs_contract_fk',
  $$INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by) VALUES (999999, 'STUDENT', 'c901')$$);
SELECT expect_rejected_by('by the student, the раководител or the декан',
  'scs_role_ck',
  $$INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by) VALUES (901, 'RECTOR', 'rektor')$$);
INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by) VALUES
  (901, 'STUDENT', 'c901'), (901, 'HEAD', 'rakovoditel');

\echo ''
\echo '=================== enrollment ==================='
SET app.actor_role = 'CANDIDATE'; SET app.actor_user = 'c901';
SELECT expect_rejected_by('no enrollment on two signatures of three',
  'application_zenroll_contract_tg',
  $$UPDATE application SET status = 'ENROLLED' WHERE id = 901$$);
INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by) VALUES (901, 'DEAN', 'h3b-dekan');
SELECT expect_accept('with all three it enrolls, opening the досие',
  $$UPDATE application SET status = 'ENROLLED' WHERE id = 901;
    INSERT INTO doctoral_student (application_id, matriculation_number) VALUES (901, 'H3B-M-0001')$$);
RESET app.actor_role; RESET app.actor_user;

\echo ''
\echo '=================== doctoral_student: the студентско досие ==================='
SELECT expect_rejected_by('a досие is for a candidature that exists',
  'doctoral_student_application_fk',
  $$INSERT INTO doctoral_student (application_id, matriculation_number) VALUES (999999, 'H3B-M-X')$$);
SELECT expect_rejected_by('that is ENROLLED',
  'doctoral_student_for_enrolled_tg',
  $$INSERT INTO doctoral_student (application_id, matriculation_number) VALUES (902, 'H3B-M-0002')$$);
SELECT expect_rejected_by('one досие per enrollment',
  'doctoral_student_application_uq',
  $$INSERT INTO doctoral_student (application_id, matriculation_number) VALUES (901, 'H3B-M-0003')$$);
-- 903 is enrolled in the same statement, so that only the number can be wrong.
INSERT INTO study_contract (id, application_id, contract_number) VALUES (903, 903, 'H3B-C-0003');
INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by) VALUES
  (903, 'STUDENT', 'c903'), (903, 'HEAD', 'rakovoditel'), (903, 'DEAN', 'h3b-dekan');
SET app.actor_role = 'CANDIDATE'; SET app.actor_user = 'c903';
SELECT expect_rejected_by('and every матичен број is its own',
  'doctoral_student_matnum_uq',
  $$UPDATE application SET status = 'ENROLLED' WHERE id = 903;
    INSERT INTO doctoral_student (application_id, matriculation_number) VALUES (903, 'H3B-M-0001')$$);
RESET app.actor_role; RESET app.actor_user;
