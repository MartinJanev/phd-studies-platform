-- H.3b: the constraints and triggers of V1__initial_schema.sql that no test named yet, each
-- named by the check that proves it fires. Run by SqlScriptTest on a fresh, fully migrated
-- database.
--
-- V1_constraint_tests.sql exercises most of these rules without saying which one refused.
-- Here every rejection is asserted to come from the named constraint, or from the trigger's own
-- function. The touch triggers are checked by what they do: an UPDATE moves updated_at.
--
-- Not here: the application table's touch trigger. Its line in untested-constraints.txt sits
-- next to one that a pending branch deletes, so it is left for after that branch merges.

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

-- A touch trigger: after p_update, the row p_where of p_table has an updated_at later than the
-- stale value it was given first.
CREATE OR REPLACE FUNCTION expect_touched(p_label text, p_table text, p_where text, p_update text)
RETURNS text LANGUAGE plpgsql AS $$
DECLARE v_after timestamptz;
BEGIN
    EXECUTE format('ALTER TABLE %I DISABLE TRIGGER USER', p_table);
    EXECUTE format('UPDATE %I SET updated_at = TIMESTAMPTZ ''2000-01-01 00:00+00'' WHERE %s', p_table, p_where);
    EXECUTE format('ALTER TABLE %I ENABLE TRIGGER USER', p_table);
    EXECUTE p_update;
    EXECUTE format('SELECT updated_at FROM %I WHERE %s', p_table, p_where) INTO v_after;
    IF v_after > TIMESTAMPTZ '2000-01-01 00:00+00' THEN RETURN 'PASS   ' || p_label; END IF;
    RETURN 'FAIL   ' || p_label || '   <-- updated_at was not moved';
EXCEPTION WHEN others THEN
    RETURN 'FAIL   ' || p_label || '   <-- ' || SQLERRM;
END; $$;

-- ---------------------------------------------------------------- seed
-- Call 901 is published and open until 2098; call 902 is still a draft.
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
VALUES (901, 'H3B-A', 'Програма А', 'Programme A', 3, 180);
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date,
                  enrollment_deadline, selection_criteria) VALUES
  (901, '2098/2099', 'Конкурс', 'Call', 'PUBLISHED', DATE '2098-03-01', DATE '2098-10-01',
   TIMESTAMPTZ '2098-04-30 23:59+02', TIMESTAMPTZ '2098-05-15 12:00+02',
   TIMESTAMPTZ '2098-05-25 23:59+02', TIMESTAMPTZ '2098-06-10 12:00+02',
   TIMESTAMPTZ '2098-09-15 23:59+02', 'Просек.'),
  (902, '2097/2098', 'Нацрт', 'Draft', 'DRAFT', NULL, DATE '2097-10-01',
   TIMESTAMPTZ '2097-04-30 23:59+02', TIMESTAMPTZ '2097-05-15 12:00+02',
   TIMESTAMPTZ '2097-05-25 23:59+02', TIMESTAMPTZ '2097-06-10 12:00+02',
   TIMESTAMPTZ '2097-09-15 23:59+02', NULL);
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min) VALUES
  (901, 901, 901, 10, 60000, 300, 360, 8.00, 'B2'),
  (902, 902, 901, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
SELECT g, 'C' || g, 'T', 'h3b' || g || '@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', 'H3B' || g
  FROM generate_series(901, 903) g;
-- 901 is a DRAFT without a code; 902 is submitted and has its шифра.
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at) VALUES
  (901, 901, 901, NULL,       'DRAFT',     NULL),
  (902, 902, 901, 'H3B-0902', 'SUBMITTED', TIMESTAMPTZ '2098-04-20 10:00+02');

\echo ''
\echo '=================== study_program ==================='
SELECT expect_rejected_by('a programme code is unique',
  'study_program_code_uq',
  $$INSERT INTO study_program (code, name, name_en, duration_years, total_ects)
    VALUES ('H3B-A', 'Друга', 'Other', 3, 180)$$);
SELECT expect_rejected_by('third-cycle studies last at least three years',
  'study_program_duration_ck',
  $$INSERT INTO study_program (code, name, name_en, duration_years, total_ects)
    VALUES ('H3B-X', 'Кратка', 'Short', 2, 180)$$);
SELECT expect_rejected_by('and carry at least 180 ECTS',
  'study_program_total_ects_ck',
  $$INSERT INTO study_program (code, name, name_en, duration_years, total_ects)
    VALUES ('H3B-Y', 'Мала', 'Small', 3, 170)$$);
SELECT expect_touched('study_program_touch_tg moves updated_at',
  'study_program', 'id = 901', $$UPDATE study_program SET name_en = 'Programme A.' WHERE id = 901$$);

\echo ''
\echo '=================== call ==================='
SELECT expect_rejected_by('one конкурс per academic year',
  'call_academic_year_uq',
  $$INSERT INTO call (academic_year, name, name_en, teaching_starts_on, submission_deadline,
                      preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
    VALUES ('2098/2099', 'Втор', 'Second', DATE '2098-10-01', TIMESTAMPTZ '2098-04-30 23:59+02',
            TIMESTAMPTZ '2098-05-15 12:00+02', TIMESTAMPTZ '2098-05-25 23:59+02',
            TIMESTAMPTZ '2098-06-10 12:00+02', TIMESTAMPTZ '2098-09-15 23:59+02')$$);
SELECT expect_rejected_by('the academic year reads YYYY/YYYY',
  'call_academic_year_fmt_ck',
  $$INSERT INTO call (academic_year, name, name_en, teaching_starts_on, submission_deadline,
                      preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
    VALUES ('2096-97', 'Формат', 'Format', DATE '2096-10-01', TIMESTAMPTZ '2096-04-30 23:59+02',
            TIMESTAMPTZ '2096-05-15 12:00+02', TIMESTAMPTZ '2096-05-25 23:59+02',
            TIMESTAMPTZ '2096-06-10 12:00+02', TIMESTAMPTZ '2096-09-15 23:59+02')$$);
SELECT expect_rejected_by('the status is one of the five lifecycle states',
  'call_status_ck',
  $$INSERT INTO call (academic_year, name, name_en, status, published_on, teaching_starts_on,
                      submission_deadline, preliminary_list_date, appeal_deadline, final_list_date,
                      enrollment_deadline, selection_criteria)
    VALUES ('2095/2096', 'Статус', 'Status', 'OPEN', DATE '2095-03-01', DATE '2095-10-01',
            TIMESTAMPTZ '2095-04-30 23:59+02', TIMESTAMPTZ '2095-05-15 12:00+02',
            TIMESTAMPTZ '2095-05-25 23:59+02', TIMESTAMPTZ '2095-06-10 12:00+02',
            TIMESTAMPTZ '2095-09-15 23:59+02', 'Просек.')$$);
SELECT expect_rejected_by('a конкурс past DRAFT has a publication date',
  'call_published_on_required_ck',
  $$INSERT INTO call (academic_year, name, name_en, status, teaching_starts_on,
                      submission_deadline, preliminary_list_date, appeal_deadline, final_list_date,
                      enrollment_deadline)
    VALUES ('2094/2095', 'Објава', 'Published', 'PUBLISHED', DATE '2094-10-01',
            TIMESTAMPTZ '2094-04-30 23:59+02', TIMESTAMPTZ '2094-05-15 12:00+02',
            TIMESTAMPTZ '2094-05-25 23:59+02', TIMESTAMPTZ '2094-06-10 12:00+02',
            TIMESTAMPTZ '2094-09-15 23:59+02')$$);
SELECT expect_touched('call_touch_tg moves updated_at',
  'call', 'id = 902', $$UPDATE call SET name_en = 'Draft.' WHERE id = 902$$);

\echo ''
\echo '=================== call_study_program ==================='
SELECT expect_rejected_by('a programme offer belongs to a конкурс that exists',
  'csp_call_fk',
  $$INSERT INTO call_study_program (call_id, study_program_id, available_slots, tuition_amount,
                                    ects_min, ects_min_integrated, gpa_min, english_level_min)
    VALUES (999999, 901, 10, 60000, 300, 360, 8.00, 'B2')$$);
SELECT expect_rejected_by('and to a study programme that exists',
  'csp_study_program_fk',
  $$INSERT INTO call_study_program (call_id, study_program_id, available_slots, tuition_amount,
                                    ects_min, ects_min_integrated, gpa_min, english_level_min)
    VALUES (902, 999999, 10, 60000, 300, 360, 8.00, 'B2')$$);
SELECT expect_rejected_by('it offers at least one place',
  'csp_available_slots_ck',
  $$UPDATE call_study_program SET available_slots = 0 WHERE id = 902$$);
SELECT expect_rejected_by('the школарина is not negative',
  'csp_tuition_ck',
  $$UPDATE call_study_program SET tuition_amount = -1 WHERE id = 902$$);
SELECT expect_rejected_by('the ECTS thresholds are positive',
  'csp_ects_min_ck',
  $$UPDATE call_study_program SET ects_min_integrated = 0 WHERE id = 902$$);
SELECT expect_rejected_by('the GPA threshold is on the UKIM scale',
  'csp_gpa_min_ck',
  $$UPDATE call_study_program SET gpa_min = 4.50 WHERE id = 902$$);
SELECT expect_rejected_by('the Art. 21 exception never exceeds the threshold it relaxes',
  'csp_gpa_exception_ck',
  $$UPDATE call_study_program SET gpa_min_exception = 8.50 WHERE id = 902$$);
SELECT expect_touched('call_study_program_touch_tg moves updated_at',
  'call_study_program', 'id = 902', $$UPDATE call_study_program SET available_slots = 9 WHERE id = 902$$);

\echo ''
\echo '=================== candidate ==================='
SELECT expect_rejected_by('the identity document is a лична карта or a passport',
  'candidate_identity_doc_type_ck',
  $$INSERT INTO candidate (first_name, last_name, email, date_of_birth, citizenship,
                           identity_document_type, identity_document_number)
    VALUES ('Д', 'Д', 'h3b-d@e.mk', DATE '1997-01-01', 'MK', 'DRIVING_LICENCE', 'H3B-D')$$);
SELECT expect_rejected_by('citizenship is an ISO 3166 alpha-2 code',
  'candidate_citizenship_ck',
  $$INSERT INTO candidate (first_name, last_name, email, date_of_birth, citizenship,
                           identity_document_type, identity_document_number)
    VALUES ('Е', 'Е', 'h3b-e@e.mk', DATE '1997-01-01', 'mk', 'NATIONAL_ID', 'H3B-E')$$);
SELECT expect_rejected_by('one person per identity document',
  'candidate_identity_doc_uq',
  $$INSERT INTO candidate (first_name, last_name, email, date_of_birth, citizenship,
                           identity_document_type, identity_document_number)
    VALUES ('Ж', 'Ж', 'h3b-f@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', 'H3B901')$$);
SELECT expect_touched('candidate_touch_tg moves updated_at',
  'candidate', 'id = 903', $$UPDATE candidate SET phone = '070000000' WHERE id = 903$$);

\echo ''
\echo '=================== application ==================='
SELECT expect_rejected_by('a candidature is by a candidate who exists',
  'application_candidate_fk',
  $$INSERT INTO application (candidate_id, call_study_program_id) VALUES (999999, 901)$$);
SELECT expect_rejected_by('for a programme offer that exists',
  'application_csp_fk',
  $$INSERT INTO application (candidate_id, call_study_program_id) VALUES (903, 999999)$$);
SELECT expect_rejected_by('one candidature per candidate and programme offer',
  'application_candidate_csp_uq',
  $$INSERT INTO application (candidate_id, call_study_program_id) VALUES (901, 901)$$);
SELECT expect_rejected_by('a шифра is never issued twice (Art. 26(3))',
  'application_code_uq',
  $$INSERT INTO application (candidate_id, call_study_program_id, application_code, status, submitted_at)
    VALUES (903, 901, 'H3B-0902', 'SUBMITTED', TIMESTAMPTZ '2098-04-21 10:00+02')$$);
SELECT expect_rejected_by('an issued шифра does not change (Art. 26(3))',
  'application_code_immutable_tg',
  $$UPDATE application SET application_code = 'H3B-9999' WHERE id = 902$$);
SELECT expect_rejected_by('nothing is submitted after the рок (Art. 30)',
  'application_submission_window_tg',
  $$INSERT INTO application (candidate_id, call_study_program_id, status, submitted_at)
    VALUES (903, 901, 'SUBMITTED', TIMESTAMPTZ '2098-05-01 10:00+02')$$);
SELECT expect_rejected_by('nor to a конкурс that is not published (Art. 20)',
  'application_submission_window_tg',
  $$INSERT INTO application (candidate_id, call_study_program_id, status, submitted_at)
    VALUES (903, 902, 'SUBMITTED', TIMESTAMPTZ '2097-04-20 10:00+02')$$);
SELECT expect_touched('application_touch_tg moves updated_at',
  'application', 'id = 901', $$UPDATE application SET research_interest = 'Машинско учење' WHERE id = 901$$);

\echo ''
\echo '=================== prior_education ==================='
SELECT expect_rejected_by('prior education belongs to a candidature that exists',
  'prior_education_application_fk',
  $$INSERT INTO prior_education (application_id, kind, institution, program_name, ects, gpa, completed_on)
    VALUES (999999, 'FIRST_CYCLE', 'ФИНКИ', 'Инф', 180, 8.50, DATE '2020-06-01')$$);
SELECT expect_rejected_by('the kind is one Art. 21 / 22 names',
  'prior_education_kind_ck',
  $$INSERT INTO prior_education (application_id, kind, institution, program_name, ects, gpa, completed_on)
    VALUES (901, 'THIRD_CYCLE', 'ФИНКИ', 'Инф', 180, 8.50, DATE '2020-06-01')$$);
SELECT expect_rejected_by('ECTS are not negative',
  'prior_education_ects_ck',
  $$INSERT INTO prior_education (application_id, kind, institution, program_name, ects, gpa, completed_on)
    VALUES (901, 'FIRST_CYCLE', 'ФИНКИ', 'Инф', -1, 8.50, DATE '2020-06-01')$$);
SELECT expect_rejected_by('the просек is on the UKIM scale',
  'prior_education_gpa_ck',
  $$INSERT INTO prior_education (application_id, kind, institution, program_name, ects, gpa, completed_on)
    VALUES (901, 'FIRST_CYCLE', 'ФИНКИ', 'Инф', 180, 10.50, DATE '2020-06-01')$$);
SELECT expect_accept('a first cycle on a draft candidature',
  $$INSERT INTO prior_education (id, application_id, kind, institution, program_name, ects, gpa, completed_on)
    VALUES (901, 901, 'FIRST_CYCLE', 'ФИНКИ', 'Инф', 180, 8.50, DATE '2020-06-01')$$);
SELECT expect_rejected_by('each cycle is declared once, so збирно and посебно are well defined (Art. 21)',
  'prior_education_application_kind_uq',
  $$INSERT INTO prior_education (application_id, kind, institution, program_name, ects, gpa, completed_on)
    VALUES (901, 'FIRST_CYCLE', 'УГД', 'Инф', 180, 9.00, DATE '2021-06-01')$$);
SELECT expect_touched('prior_education_touch_tg moves updated_at',
  'prior_education', 'id = 901', $$UPDATE prior_education SET gpa = 8.60 WHERE id = 901$$);
