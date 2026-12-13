-- H.3b: the constraints and triggers of V3__mentors_and_capacity.sql that no test named
-- yet, each named by the check that proves it fires. Run by SqlScriptTest on a fresh, fully
-- migrated database.
--
-- The capacity guard itself is proven in V3_capacity_tests.sql. The professor and mentor rows
-- here take ids from 901 up, clear of the catalogue's and of any seeded mentor list.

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
-- A конкурс open until 2098, so the mentor list may still be added to (Art. 46(2)).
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
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
SELECT g, 'C' || g, 'T', 'h3b' || g || '@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', 'H3B' || g
  FROM generate_series(901, 902) g;
INSERT INTO application (id, candidate_id, call_study_program_id, status)
VALUES (901, 901, 901, 'DRAFT');

\echo ''
\echo '=================== call_study_program_mentor: the accredited list (Art. 20(3)) ==================='
SELECT expect_rejected_by('a listing is for a programme offer that exists',
  'cspm_csp_fk',
  $$INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (999999, 901, 2)$$);
SELECT expect_rejected_by('of a mentor who exists',
  'cspm_mentor_fk',
  $$INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (901, 999999, 2)$$);
SELECT expect_rejected_by('with at least one place',
  'cspm_slots_ck',
  $$INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (901, 901, 0)$$);
SELECT expect_accept('the mentor with two places',
  $$INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (901, 901, 2)$$);

\echo ''
\echo '=================== application.proposed_mentor_id ==================='
SELECT expect_rejected_by('a candidature proposes a mentor who exists',
  'application_proposed_mentor_fk',
  $$INSERT INTO application (candidate_id, call_study_program_id, proposed_mentor_id, status)
    VALUES (902, 901, 999999, 'DRAFT')$$);

\echo ''
\echo '=================== mentor_consent (Art. 31) ==================='
SELECT expect_rejected_by('a consent is for a candidature that exists',
  'mentor_consent_application_fk',
  $$INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (999999, 901, 'INITIAL', TRUE)$$);
SELECT expect_rejected_by('given by a mentor who exists',
  'mentor_consent_mentor_fk',
  $$INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (901, 999999, 'INITIAL', TRUE)$$);
SELECT expect_rejected_by('at the INITIAL or the FINAL stage',
  'mentor_consent_stage_ck',
  $$INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (901, 901, 'INTERIM', TRUE)$$);
SELECT expect_accept('the initial consent',
  $$INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (901, 901, 'INITIAL', TRUE)$$);
SELECT expect_rejected_by('once per stage and candidature',
  'mentor_consent_app_stage_uq',
  $$INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (901, 901, 'INITIAL', FALSE)$$);

\echo ''
\echo '=================== mentor ==================='
SELECT expect_touched('mentor_touch_tg moves updated_at',
  'mentor', 'id = 901', $$UPDATE mentor SET active = FALSE WHERE id = 901$$);
