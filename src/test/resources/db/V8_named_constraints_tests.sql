-- H.3b: every constraint and trigger of V8__appeals.sql, each named by the check that proves
-- it fires. Run by SqlScriptTest on a fresh, fully migrated database.
--
-- V8_appeal_tests.sql exercises these rules without saying which one refused. Here every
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
-- The конкурс lies in 2098, so the appeal рок (V16) is still open whenever this runs.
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
SELECT g, 'C' || g, 'T', 'h3b' || g || '@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', 'H3B' || g
  FROM generate_series(901, 902) g;
-- 901 appeals its preliminary rejection; 902 is still ranked and has nothing to appeal yet.
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at) VALUES
  (901, 901, 901, 'H3B-0901', 'PRELIMINARY_REJECTED', TIMESTAMPTZ '2098-04-20 10:00+02'),
  (902, 902, 901, 'H3B-0902', 'RANKED',               TIMESTAMPTZ '2098-04-20 10:00+02');
SET app.actor_role = 'CANDIDATE'; SET app.actor_user = 'c901';
UPDATE application SET status = 'APPEAL_SUBMITTED' WHERE id = 901;
RESET app.actor_role; RESET app.actor_user;

\echo ''
\echo '=================== filing (Art. 28) ==================='
SELECT expect_rejected_by('an appeal is against an application that exists',
  'appeal_application_fk',
  $$INSERT INTO appeal (application_id, appeal_type_code, preliminary_status, rationale)
    VALUES (999999, 'RANKING', 'PRELIMINARY_REJECTED', 'Образложение.')$$);
SELECT expect_rejected_by('only while the application is APPEAL_SUBMITTED',
  'appeal_when_appealing_tg',
  $$INSERT INTO appeal (application_id, appeal_type_code, preliminary_status, rationale)
    VALUES (902, 'RANKING', 'PRELIMINARY_REJECTED', 'Образложение.')$$);
SELECT expect_rejected_by('the тип на приговор is a known one',
  'appeal_type_fk',
  $$INSERT INTO appeal (application_id, appeal_type_code, preliminary_status, rationale)
    VALUES (901, 'NONSENSE', 'PRELIMINARY_REJECTED', 'Образложение.')$$);
SELECT expect_accept('a приговор against the ranking',
  $$INSERT INTO appeal (id, application_id, appeal_type_code, preliminary_status, rationale)
    VALUES (901, 901, 'RANKING', 'PRELIMINARY_REJECTED', 'Мислам дека рангирањето е погрешно.')$$);

\echo ''
\echo '=================== its documents ==================='
SELECT expect_rejected_by('a document belongs to an appeal that exists',
  'appeal_document_appeal_fk',
  $$INSERT INTO appeal_document (appeal_id, file_name, content_type, storage_ref)
    VALUES (999999, 'dokaz.pdf', 'application/pdf', 'x/dokaz.pdf')$$);
SELECT expect_rejected_by('in an allowed format',
  'appeal_document_format_fk',
  $$INSERT INTO appeal_document (appeal_id, file_name, content_type, storage_ref)
    VALUES (901, 'dokaz.exe', 'application/x-msdownload', 'x/dokaz.exe')$$);
SELECT expect_accept('a PDF attached to the приговор',
  $$INSERT INTO appeal_document (appeal_id, file_name, content_type, storage_ref)
    VALUES (901, 'dokaz.pdf', 'application/pdf', 'x/dokaz.pdf')$$);

\echo ''
\echo '=================== the decision (Art. 28(3)) ==================='
SELECT expect_rejected_by('the decision is ACCEPTED / PARTIALLY_ACCEPTED / REJECTED',
  'appeal_decision_ck',
  $$UPDATE appeal SET decision = 'POSTPONED', decided_by = 'sovet', decided_at = now() WHERE id = 901$$);
SELECT expect_rejected_by('a decision names who decided',
  'appeal_decision_shape_ck',
  $$UPDATE appeal SET decision = 'REJECTED', decided_at = now() WHERE id = 901$$);
SELECT expect_rejected_by('and when',
  'appeal_decision_shape_ck',
  $$UPDATE appeal SET decision = 'REJECTED', decided_by = 'sovet' WHERE id = 901$$);
SELECT expect_accept('the совет rejects the приговор',
  $$UPDATE appeal SET decision = 'REJECTED', decision_rationale = 'Рангирањето е точно.',
                      decided_by = 'sovet', decided_at = now() WHERE id = 901$$);
SELECT expect_rejected_by('and that decision is final',
  'appeal_decision_final_tg',
  $$UPDATE appeal SET decision = 'ACCEPTED' WHERE id = 901$$);
SELECT expect_rejected_by('it is not withdrawn either',
  'appeal_decision_final_tg',
  $$UPDATE appeal SET decision = NULL, decided_by = NULL, decided_at = NULL WHERE id = 901$$);
