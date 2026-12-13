-- H.3b: every constraint and trigger of V7__lists.sql, each named by the check that
-- proves it fires. Run by SqlScriptTest on a fresh, fully migrated database.
--
-- V7_list_tests.sql exercises these rules without saying which one refused. Here every
-- rejection is asserted to come from the named constraint, or from the trigger's own function.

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
-- Two programmes on one closed конкурс (Art. 26(1), V40: lists come after closing). The
-- applications are RANKED, which neither occupies a mentor place (V3) nor blocks a
-- прелиминарна листа (V40).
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
  FROM generate_series(901, 904) g;
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at) VALUES
  (901, 901, 901, 'H3B-0901', 'RANKED', TIMESTAMPTZ '2026-04-20 10:00+02'),
  (902, 902, 901, 'H3B-0902', 'RANKED', TIMESTAMPTZ '2026-04-20 10:00+02'),
  (903, 903, 902, 'H3B-0903', 'RANKED', TIMESTAMPTZ '2026-04-20 10:00+02'),
  (904, 904, 901, 'H3B-0904', 'RANKED', TIMESTAMPTZ '2026-04-20 10:00+02');
UPDATE call SET status = 'ACTIVE' WHERE id = 901;
UPDATE call SET status = 'CLOSED' WHERE id = 901;

\echo ''
\echo '=================== admission_list ==================='
SELECT expect_rejected_by('a list belongs to a конкурс programme that exists',
  'admission_list_csp_fk',
  $$INSERT INTO admission_list (call_study_program_id, list_type) VALUES (999999, 'PRELIMINARY_ADMITTED')$$);
SELECT expect_accept('the прелиминарна листа of programme A',
  $$INSERT INTO admission_list (id, call_study_program_id, list_type) VALUES (901, 901, 'PRELIMINARY_ADMITTED')$$);
SELECT expect_rejected_by('one list of each type per programme',
  'admission_list_csp_type_uq',
  $$INSERT INTO admission_list (call_study_program_id, list_type) VALUES (901, 'PRELIMINARY_ADMITTED')$$);
SELECT expect_rejected_by('a published list says when it was published',
  'admission_list_published_shape_ck',
  $$INSERT INTO admission_list (call_study_program_id, list_type, published, published_by)
    VALUES (901, 'PRELIMINARY_REJECTED', TRUE, 'sovet')$$);
SELECT expect_rejected_by('and by whom',
  'admission_list_published_shape_ck',
  $$INSERT INTO admission_list (call_study_program_id, list_type, published, published_at)
    VALUES (901, 'PRELIMINARY_REJECTED', TRUE, now())$$);
SELECT expect_rejected_by('an unpublished list carries no publication data',
  'admission_list_published_shape_ck',
  $$INSERT INTO admission_list (call_study_program_id, list_type, published_at, published_by)
    VALUES (901, 'PRELIMINARY_REJECTED', now(), 'sovet')$$);

\echo ''
\echo '=================== admission_list_entry ==================='
SELECT expect_rejected_by('an entry is on a list that exists',
  'ale_list_fk',
  $$INSERT INTO admission_list_entry (admission_list_id, application_id) VALUES (999999, 901)$$);
SELECT expect_rejected_by('an entry is an application that exists',
  'ale_application_fk',
  $$INSERT INTO admission_list_entry (admission_list_id, application_id) VALUES (901, 999999)$$);
SELECT expect_rejected_by('a rank is positive',
  'ale_rank_ck',
  $$INSERT INTO admission_list_entry (admission_list_id, application_id, rank) VALUES (901, 901, 0)$$);
SELECT expect_rejected_by('an application of programme B is not on programme A''s list',
  'ale_same_programme_tg',
  $$INSERT INTO admission_list_entry (admission_list_id, application_id, rank) VALUES (901, 903, 1)$$);
SELECT expect_accept('programme A''s applications on its list',
  $$INSERT INTO admission_list_entry (admission_list_id, application_id, rank) VALUES (901, 901, 1), (901, 902, 2)$$);
SELECT expect_rejected_by('an application is on a list once',
  'ale_list_application_uq',
  $$INSERT INTO admission_list_entry (admission_list_id, application_id, rank) VALUES (901, 901, 3)$$);
SELECT expect_rejected_by('nor moved to another programme''s list',
  'ale_same_programme_tg',
  $$UPDATE admission_list_entry SET application_id = 903 WHERE admission_list_id = 901 AND application_id = 902$$);

\echo ''
\echo '=================== a published list is immutable (Art. 29(3)) ==================='
UPDATE admission_list SET published = TRUE, published_at = now(), published_by = 'sovet' WHERE id = 901;
SELECT expect_rejected_by('a published list is not changed',
  'admission_list_immutable_tg',
  $$UPDATE admission_list SET published_by = 'someone else' WHERE id = 901$$);
SELECT expect_rejected_by('nor deleted',
  'admission_list_immutable_tg',
  $$DELETE FROM admission_list WHERE id = 901$$);
SELECT expect_rejected_by('its entries are not re-ranked',
  'ale_immutable_tg',
  $$UPDATE admission_list_entry SET rank = 5 WHERE admission_list_id = 901 AND application_id = 901$$);
SELECT expect_rejected_by('nor removed',
  'ale_immutable_tg',
  $$DELETE FROM admission_list_entry WHERE admission_list_id = 901 AND application_id = 902$$);
SELECT expect_rejected_by('nor added to',
  'ale_immutable_tg',
  $$INSERT INTO admission_list_entry (admission_list_id, application_id) VALUES (901, 904)$$);
SET app.admin_override = 'true';
SELECT expect_accept('the audited administrative override may correct one',
  $$UPDATE admission_list_entry SET rank = 3 WHERE admission_list_id = 901 AND application_id = 902$$);
RESET app.admin_override;
