-- RC.7: V74__annual_report_lifecycle.sql, each constraint and guard named by the check that
-- proves it fires. Run by SqlScriptTest on a fresh, fully migrated database.
--
-- The student prepares the report, the mentor approves it, the совет decides (by analogy with
-- Art. 41(3); open question #14). Who decides is a row in annual_report_allowed_transition.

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
VALUES (901, 'RC7-A', 'Програма А', 'Programme A', 3, 180);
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
VALUES (901, 'Ментор', 'Тестовски', 'rc7-mentor@finki.ukim.mk', 'проф. д-р');
INSERT INTO mentor (id, professor_id) VALUES (901, 901);
INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (901, 901, 5);
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
SELECT g, 'C' || g, 'T', 'rc7' || g || '@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', 'RC7' || g
  FROM generate_series(901, 902) g;
-- 901 is on the конечна листа with the mentor's final consent; 902 is a draft.
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
VALUES (901, 901, 901, 'RC7-0901', 'FINAL_ACCEPTED', TIMESTAMPTZ '2098-04-20 10:00+02', 901);
INSERT INTO application (id, candidate_id, call_study_program_id, status) VALUES (902, 902, 901, 'DRAFT');
INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (901, 901, 'FINAL', TRUE);
INSERT INTO app_user (username, password_hash, full_name, email, role, active)
VALUES ('rc7-dekan', 'x', 'Декан', 'rc7-dekan@e.mk', 'DEAN', TRUE);
-- 901 enrolls the legal way (Art. 32): the signed contract, then the student record.
INSERT INTO study_contract (id, application_id, contract_number) VALUES (901, 901, 'RC7-C-0001');
INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by) VALUES
  (901, 'STUDENT', 'c901'), (901, 'HEAD', 'rakovoditel'), (901, 'DEAN', 'rc7-dekan');
SET app.actor_role = 'CANDIDATE'; SET app.actor_user = 'c901';
BEGIN;
UPDATE application SET status = 'ENROLLED' WHERE id = 901;
INSERT INTO doctoral_student (id, application_id, matriculation_number) VALUES (901, 901, 'RC7-M-0001');
COMMIT;
RESET app.actor_role; RESET app.actor_user;
INSERT INTO doctoral_annual_report (id, doctoral_student_id, academic_year) VALUES (901, 901, '2098/2099');

\echo ''
\echo '=================== the edges are rows ==================='
SELECT CASE WHEN string_agg(from_status || '>' || to_status || ':' || actor_role, ' ' ORDER BY from_status, to_status)
            = 'COORDINATOR_REVISION>SUBMITTED:CANDIDATE DRAFT>SUBMITTED:CANDIDATE '
           || 'SUBMITTED>SUPERVISOR_APPROVED:MENTOR SUBMITTED>SUPERVISOR_REVISION:MENTOR '
           || 'SUPERVISOR_APPROVED>APPROVED:SP_COUNCIL SUPERVISOR_APPROVED>COORDINATOR_REVISION:SP_COUNCIL '
           || 'SUPERVISOR_REVISION>SUBMITTED:CANDIDATE'
            THEN 'PASS   exactly the seven edges, the last two the council''s'
            ELSE 'FAIL   the edges are not the seven V74 wrote' END
  FROM annual_report_allowed_transition;
SELECT expect_rejected_by('two states do not share a place in the order', 'annual_report_status_sort_uq',
  $$INSERT INTO annual_report_status (code, sort_order) VALUES ('X', 1)$$);
SELECT expect_rejected_by('an edge starts at a state', 'annual_report_transition_from_fk',
  $$INSERT INTO annual_report_allowed_transition (from_status, to_status, actor_role) VALUES ('X', 'DRAFT', 'MENTOR')$$);
SELECT expect_rejected_by('and ends at one', 'annual_report_transition_to_fk',
  $$INSERT INTO annual_report_allowed_transition (from_status, to_status, actor_role) VALUES ('DRAFT', 'X', 'MENTOR')$$);
SELECT expect_rejected_by('for a role that exists', 'annual_report_transition_role_fk',
  $$INSERT INTO annual_report_allowed_transition (from_status, to_status, actor_role) VALUES ('DRAFT', 'APPROVED', 'X')$$);
SELECT expect_rejected_by('and it goes somewhere', 'annual_report_transition_no_self_ck',
  $$INSERT INTO annual_report_allowed_transition (from_status, to_status, actor_role) VALUES ('DRAFT', 'DRAFT', 'MENTOR')$$);
SELECT expect_rejected_by('once per role', 'annual_report_transition_uq',
  $$INSERT INTO annual_report_allowed_transition (from_status, to_status, actor_role) VALUES ('DRAFT', 'SUBMITTED', 'CANDIDATE')$$);

\echo ''
\echo '=================== the codes are the lookup''s ==================='
SELECT expect_rejected_by('a report is in a known state', 'doctoral_annual_report_status_fk',
  $$INSERT INTO doctoral_annual_report (doctoral_student_id, academic_year, status) VALUES (901, '2099/2100', 'PUBLISHED')$$);
SELECT expect_rejected_by('the audit row names a known state before', 'annual_report_change_from_fk',
  $$INSERT INTO doctoral_annual_report_status_change (annual_report_id, from_status, to_status, actor_role, actor_user)
    VALUES (901, 'X', 'SUBMITTED', 'CANDIDATE', 'c901')$$);
SELECT expect_rejected_by('a known state after', 'annual_report_change_to_fk',
  $$INSERT INTO doctoral_annual_report_status_change (annual_report_id, from_status, to_status, actor_role, actor_user)
    VALUES (901, 'DRAFT', 'X', 'CANDIDATE', 'c901')$$);
SELECT expect_rejected_by('and a known role', 'annual_report_change_role_fk',
  $$INSERT INTO doctoral_annual_report_status_change (annual_report_id, from_status, to_status, actor_role, actor_user)
    VALUES (901, 'DRAFT', 'SUBMITTED', 'X', 'c901')$$);

\echo ''
\echo '=================== doctoral_annual_report_status_guard ==================='
SELECT expect_rejected_by('a move names its actor', 'doctoral_annual_report_status_guard',
  $$UPDATE doctoral_annual_report SET status = 'SUBMITTED' WHERE id = 901$$);
SET app.actor_role = 'CANDIDATE'; SET app.actor_user = 'c901';
SELECT expect_rejected_by('the student cannot approve their own report', 'doctoral_annual_report_status_guard',
  $$UPDATE doctoral_annual_report SET status = 'APPROVED' WHERE id = 901$$);
SELECT expect_accept('the student submits it',
  $$UPDATE doctoral_annual_report SET status = 'SUBMITTED' WHERE id = 901$$);
SET app.actor_role = 'SP_COUNCIL'; SET app.actor_user = 'sovet';
SELECT expect_rejected_by('the council does not skip the mentor', 'doctoral_annual_report_status_guard',
  $$UPDATE doctoral_annual_report SET status = 'APPROVED' WHERE id = 901$$);
SET app.actor_role = 'MENTOR'; SET app.actor_user = 'mentor';
SELECT expect_rejected_by('a mentor returns it only with a reason', 'doctoral_annual_report_status_guard',
  $$UPDATE doctoral_annual_report SET status = 'SUPERVISOR_REVISION' WHERE id = 901$$);
SELECT expect_accept('the mentor approves it',
  $$UPDATE doctoral_annual_report SET status = 'SUPERVISOR_APPROVED' WHERE id = 901$$);
-- An account that may act as any role, so that V37's programme check does not answer first.
INSERT INTO app_user (username, password_hash, full_name, email, role, active, can_act_as_any_role)
VALUES ('rc7-koordinator', 'x', 'K', 'rc7-k@e.mk', 'SYSTEM_ADMIN', TRUE, TRUE);
SET app.actor_role = 'COORDINATOR'; SET app.actor_user = 'rc7-koordinator';
SELECT expect_rejected_by('the coordinator no longer makes the final decision', 'doctoral_annual_report_status_guard',
  $$UPDATE doctoral_annual_report SET status = 'APPROVED' WHERE id = 901$$);
SET app.actor_role = 'SP_COUNCIL'; SET app.actor_user = 'sovet'; SET app.transition_note = '   ';
SELECT expect_rejected_by('the council returns it only with a reason', 'doctoral_annual_report_status_guard',
  $$UPDATE doctoral_annual_report SET status = 'COORDINATOR_REVISION' WHERE id = 901$$);
SET app.transition_note = 'нема план';
SELECT expect_accept('with one, it goes back',
  $$UPDATE doctoral_annual_report SET status = 'COORDINATOR_REVISION' WHERE id = 901$$);
SELECT CASE WHEN EXISTS (SELECT 1 FROM doctoral_annual_report_status_change
                          WHERE annual_report_id = 901 AND to_status = 'COORDINATOR_REVISION'
                            AND actor_role = 'SP_COUNCIL' AND actor_user = 'sovet' AND note = 'нема план')
            THEN 'PASS   the audit row says who decided and why'
            ELSE 'FAIL   no audit row for the council''s decision' END;
RESET app.actor_role; RESET app.actor_user; RESET app.transition_note;
