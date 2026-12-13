-- H.3b: the constraints of V5__documents.sql that no test named yet, each named by the check
-- that proves it fires. Run by SqlScriptTest on a fresh, fully migrated database.
--
-- Not here: the trigger that gates submission on complete documents. V5_document_tests.sql
-- exercises it without naming it. Its line in untested-constraints.txt sits next to one that
-- a pending branch deletes, so it is left for after that branch merges.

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
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
VALUES (901, 'C901', 'T', 'h3b901@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', 'H3B901');
INSERT INTO application (id, candidate_id, call_study_program_id, status)
VALUES (901, 901, 901, 'DRAFT');

\echo ''
\echo '=================== call_study_program_required_document (Art. 25) ==================='
SELECT expect_rejected_by('a required document is set for a programme offer that exists',
  'cspreqdoc_csp_fk',
  $$INSERT INTO call_study_program_required_document (call_study_program_id, document_type_code)
    VALUES (999999, 'CV')$$);
SELECT expect_rejected_by('and is a document type that exists',
  'cspreqdoc_type_fk',
  $$INSERT INTO call_study_program_required_document (call_study_program_id, document_type_code)
    VALUES (901, 'NO_SUCH')$$);

\echo ''
\echo '=================== application_document ==================='
SELECT expect_rejected_by('a document is uploaded to a candidature that exists',
  'appdoc_application_fk',
  $$INSERT INTO application_document (application_id, document_type_code, file_name, content_type, storage_ref)
    VALUES (999999, 'CV', 'cv.pdf', 'application/pdf', 'x/cv.pdf')$$);
SELECT expect_rejected_by('as a document type that exists',
  'appdoc_type_fk',
  $$INSERT INTO application_document (application_id, document_type_code, file_name, content_type, storage_ref)
    VALUES (901, 'NO_SUCH', 'cv.pdf', 'application/pdf', 'x/cv.pdf')$$);
SELECT expect_rejected_by('its size is not negative',
  'appdoc_size_ck',
  $$INSERT INTO application_document (application_id, document_type_code, file_name, content_type, storage_ref, size_bytes)
    VALUES (901, 'CV', 'cv.pdf', 'application/pdf', 'x/cv.pdf', -1)$$);
SELECT expect_accept('a CV in PDF',
  $$INSERT INTO application_document (application_id, document_type_code, file_name, content_type, storage_ref, size_bytes)
    VALUES (901, 'CV', 'cv.pdf', 'application/pdf', 'x/cv.pdf', 1024)$$);
