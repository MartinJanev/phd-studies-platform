-- H.3b: the trigger of V19__final_list_readiness.sql, named by the check that proves it fires.
-- Run by SqlScriptTest on a fresh, fully migrated database.
--
-- Art. 28/29: the конечна листа is established only once every candidature of the programme
-- is resolved; one still under review, ranked or appealing blocks it.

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
-- Programme A still has a RANKED candidature; programme B's only one is PRELIMINARY_REJECTED,
-- which is resolved.
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
  (901, 'H3B-A', 'Програма А', 'Programme A', 3, 180),
  (902, 'H3B-B', 'Програма Б', 'Programme B', 3, 180);
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date,
                  enrollment_deadline, selection_criteria)
VALUES (901, '2026/2027', 'Конкурс', 'Call', 'PUBLISHED', DATE '2026-03-01', DATE '2026-10-01',
        TIMESTAMPTZ '2026-04-30 23:59+02', TIMESTAMPTZ '2026-05-15 12:00+02',
        TIMESTAMPTZ '2026-05-25 23:59+02', TIMESTAMPTZ '2026-06-10 12:00+02',
        TIMESTAMPTZ '2026-09-15 23:59+02', 'Просек.');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min) VALUES
  (901, 901, 901, 10, 60000, 300, 360, 8.00, 'B2'),
  (902, 901, 902, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
SELECT g, 'C' || g, 'T', 'h3b' || g || '@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', 'H3B' || g
  FROM generate_series(901, 902) g;
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at) VALUES
  (901, 901, 901, 'H3B-0901', 'RANKED',               TIMESTAMPTZ '2026-04-20 10:00+02'),
  (902, 902, 902, 'H3B-0902', 'PRELIMINARY_REJECTED', TIMESTAMPTZ '2026-04-20 10:00+02');
UPDATE call SET status = 'ACTIVE' WHERE id = 901;
UPDATE call SET status = 'CLOSED' WHERE id = 901;

\echo ''
\echo '=================== the конечна листа waits for every candidature (Art. 28/29) ==================='
SELECT expect_rejected_by('not while a candidature is still RANKED',
  'admission_list_final_readiness_tg',
  $$INSERT INTO admission_list (call_study_program_id, list_type) VALUES (901, 'FINAL')$$);
SELECT expect_accept('a прелиминарна листа is not held up by it',
  $$INSERT INTO admission_list (call_study_program_id, list_type) VALUES (901, 'PRELIMINARY_ADMITTED')$$);
SELECT expect_accept('a programme whose candidatures are all resolved gets its конечна листа',
  $$INSERT INTO admission_list (call_study_program_id, list_type) VALUES (902, 'FINAL')$$);
