-- H.3b: the constraints and the guard of V2__status_machine_audit_and_guard.sql that no test
-- named yet, each named by the check that proves it fires. Run by SqlScriptTest on a fresh,
-- fully migrated database.
--
-- The inline REFERENCES of allowed_transition and application_status_change carry the names
-- PostgreSQL gives them (<table>_<column>_fkey). V2_transition_tests.sql and the transition
-- matrix prove the guard's edges; this proves that their refusals come from the guard.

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
\echo '=================== application_status ==================='
SELECT expect_rejected_by('each status has its own place in the order',
  'application_status_sort_uq',
  $$INSERT INTO application_status (code, sort_order)
    SELECT 'H3B_STATUS', sort_order FROM application_status WHERE code = 'DRAFT'$$);

\echo ''
\echo '=================== allowed_transition: an edge names real statuses and a real role ==================='
SELECT expect_rejected_by('from a status that exists',
  'allowed_transition_from_status_fkey',
  $$INSERT INTO allowed_transition (from_status, to_status, actor_role) VALUES ('NO_SUCH', 'SUBMITTED', 'CANDIDATE')$$);
SELECT expect_rejected_by('to a status that exists',
  'allowed_transition_to_status_fkey',
  $$INSERT INTO allowed_transition (from_status, to_status, actor_role) VALUES ('DRAFT', 'NO_SUCH', 'CANDIDATE')$$);
SELECT expect_rejected_by('by a role that exists',
  'allowed_transition_actor_role_fkey',
  $$INSERT INTO allowed_transition (from_status, to_status, actor_role) VALUES ('DRAFT', 'SUBMITTED', 'NO_SUCH')$$);
SELECT expect_rejected_by('an edge goes somewhere else',
  'allowed_transition_no_self_ck',
  $$INSERT INTO allowed_transition (from_status, to_status, actor_role) VALUES ('DRAFT', 'DRAFT', 'CANDIDATE')$$);

\echo ''
\echo '=================== application_status_change: the audit row ==================='
SELECT expect_rejected_by('it records a candidature that exists',
  'asc_application_fk',
  $$INSERT INTO application_status_change (application_id, from_status, to_status, actor_role, actor_user)
    VALUES (999999, 'DRAFT', 'SUBMITTED', 'CANDIDATE', 'c901')$$);
SELECT expect_rejected_by('a move from a status that exists',
  'application_status_change_from_status_fkey',
  $$INSERT INTO application_status_change (application_id, from_status, to_status, actor_role, actor_user)
    VALUES (901, 'NO_SUCH', 'SUBMITTED', 'CANDIDATE', 'c901')$$);
SELECT expect_rejected_by('to a status that exists',
  'application_status_change_to_status_fkey',
  $$INSERT INTO application_status_change (application_id, from_status, to_status, actor_role, actor_user)
    VALUES (901, 'DRAFT', 'NO_SUCH', 'CANDIDATE', 'c901')$$);
SELECT expect_rejected_by('by a role that exists',
  'application_status_change_actor_role_fkey',
  $$INSERT INTO application_status_change (application_id, from_status, to_status, actor_role, actor_user)
    VALUES (901, 'DRAFT', 'SUBMITTED', 'NO_SUCH', 'c901')$$);
SELECT expect_rejected_by('with a structured reason that exists (invariant 5)',
  'application_status_change_reason_code_fkey',
  $$INSERT INTO application_status_change (application_id, from_status, to_status, actor_role, actor_user, reason_code)
    VALUES (901, 'UNDER_ACADEMIC_REVIEW', 'INELIGIBLE', 'SP_COUNCIL', 'sovet', 'NO_SUCH')$$);
SELECT expect_rejected_by('and it records a move, not a standstill',
  'asc_no_self_ck',
  $$INSERT INTO application_status_change (application_id, from_status, to_status, actor_role, actor_user)
    VALUES (901, 'DRAFT', 'DRAFT', 'CANDIDATE', 'c901')$$);

\echo ''
\echo '=================== application_status_guard ==================='
SELECT expect_rejected_by('a status change names its actor',
  'application_status_guard',
  $$UPDATE application SET status = 'WITHDRAWN' WHERE id = 901$$);
SET app.actor_role = 'CANDIDATE'; SET app.actor_user = 'c901';
SELECT expect_rejected_by('and is an edge in allowed_transition for that role',
  'application_status_guard',
  $$UPDATE application SET status = 'ENROLLED' WHERE id = 901$$);
SET app.actor_role = 'MENTOR'; SET app.actor_user = 'mentor';
SELECT expect_rejected_by('a role without that edge is refused even where another role has it',
  'application_status_guard',
  $$UPDATE application SET status = 'WITHDRAWN' WHERE id = 901$$);
SET app.actor_role = 'CANDIDATE'; SET app.actor_user = 'c901';
SELECT expect_accept('the candidate withdraws their own draft',
  $$UPDATE application SET status = 'WITHDRAWN' WHERE id = 901$$);
RESET app.actor_role; RESET app.actor_user;
