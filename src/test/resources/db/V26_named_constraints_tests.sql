-- H.3b: the constraints and triggers of V26__annual_progress_reports.sql that no test named yet,
-- each named by the check that proves it fires. Run by SqlScriptTest on a fresh, fully migrated
-- database.
--
-- The doctoral student's yearly report: one per student and academic year, moved through its
-- states by the student, the mentor and the coordinator, every move audited; the external
-- conferences in it are changed only while the report is editable. (V26 cites no article:
-- open question #14.)
--
-- The inline REFERENCES carry the names PostgreSQL gives them (<table>_<column>_fkey).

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
  FROM generate_series(901, 902) g;
-- 901 is on the конечна листа with the mentor's final consent; 902 is a draft.
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
VALUES (901, 901, 901, 'H3B-0901', 'FINAL_ACCEPTED', TIMESTAMPTZ '2098-04-20 10:00+02', 901);
INSERT INTO application (id, candidate_id, call_study_program_id, status) VALUES (902, 902, 901, 'DRAFT');
INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (901, 901, 'FINAL', TRUE);
INSERT INTO app_user (username, password_hash, full_name, email, role, active)
VALUES ('h3b-dekan', 'x', 'Декан', 'h3b-dekan@e.mk', 'DEAN', TRUE);
-- 901 enrolls the legal way (Art. 32): a договор signed by all three, then the досие.
INSERT INTO study_contract (id, application_id, contract_number) VALUES (901, 901, 'H3B-C-0001');
INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by) VALUES
  (901, 'STUDENT', 'c901'), (901, 'HEAD', 'rakovoditel'), (901, 'DEAN', 'h3b-dekan');
SET app.actor_role = 'CANDIDATE'; SET app.actor_user = 'c901';
BEGIN;
UPDATE application SET status = 'ENROLLED' WHERE id = 901;
INSERT INTO doctoral_student (id, application_id, matriculation_number) VALUES (901, 901, 'H3B-M-0001');
COMMIT;
RESET app.actor_role; RESET app.actor_user;
INSERT INTO doctoral_annual_report (id, doctoral_student_id, academic_year) VALUES (901, 901, '2098/2099');

\echo ''
\echo '=================== doctoral_annual_report ==================='
SELECT expect_rejected_by('a report is a student''s who exists',
  'doctoral_annual_report_doctoral_student_id_fkey',
  $$INSERT INTO doctoral_annual_report (doctoral_student_id, academic_year) VALUES (999999, '2099/2100')$$);
SELECT expect_rejected_by('for an academic year YYYY/YYYY+1',
  'doctoral_annual_report_year_ck',
  $$INSERT INTO doctoral_annual_report (doctoral_student_id, academic_year) VALUES (901, '2099/2101')$$);
SELECT expect_rejected_by('in one of the six report states',
  'doctoral_annual_report_status_ck',
  $$INSERT INTO doctoral_annual_report (doctoral_student_id, academic_year, status) VALUES (901, '2099/2100', 'PUBLISHED')$$);
SELECT expect_rejected_by('one report per student and year',
  'doctoral_annual_report_student_year_uq',
  $$INSERT INTO doctoral_annual_report (doctoral_student_id, academic_year) VALUES (901, '2098/2099')$$);

\echo ''
\echo '=================== doctoral_annual_report_status_guard ==================='
SELECT expect_rejected_by('a move names its actor',
  'doctoral_annual_report_status_guard',
  $$UPDATE doctoral_annual_report SET status = 'SUBMITTED' WHERE id = 901$$);
SET app.report_actor_role = 'CANDIDATE'; SET app.report_actor_user = 'c901';
SELECT expect_rejected_by('the student cannot approve their own report',
  'doctoral_annual_report_status_guard',
  $$UPDATE doctoral_annual_report SET status = 'APPROVED' WHERE id = 901$$);
SELECT expect_accept('the student submits it',
  $$UPDATE doctoral_annual_report SET status = 'SUBMITTED' WHERE id = 901$$);
RESET app.report_actor_role; RESET app.report_actor_user;

\echo ''
\echo '=================== doctoral_annual_report_status_change: the audit row ==================='
SELECT expect_rejected_by('it records a report that exists',
  'doctoral_annual_report_status_change_annual_report_id_fkey',
  $$INSERT INTO doctoral_annual_report_status_change (annual_report_id, from_status, to_status, actor_role, actor_user)
    VALUES (999999, 'DRAFT', 'SUBMITTED', 'CANDIDATE', 'c901')$$);
SELECT expect_rejected_by('and a move, not a standstill',
  'annual_report_status_change_no_self_ck',
  $$INSERT INTO doctoral_annual_report_status_change (annual_report_id, from_status, to_status, actor_role, actor_user)
    VALUES (901, 'SUBMITTED', 'SUBMITTED', 'CANDIDATE', 'c901')$$);

\echo ''
\echo '=================== student_conference_participation ==================='
INSERT INTO doctoral_annual_report (id, doctoral_student_id, academic_year) VALUES (902, 901, '2099/2100');
SELECT expect_rejected_by('a conference ends no earlier than it starts',
  'conference_participation_dates_ck',
  $$INSERT INTO student_conference_participation (annual_report_id, event_name, event_start, event_end, participation_role)
    VALUES (902, 'Конференција', DATE '2099-06-02', DATE '2099-06-01', 'PRESENTER')$$);
SELECT expect_rejected_by('the student presented, co-authored or attended',
  'conference_participation_role_ck',
  $$INSERT INTO student_conference_participation (annual_report_id, event_name, event_start, event_end, participation_role)
    VALUES (902, 'Конференција', DATE '2099-06-01', DATE '2099-06-02', 'ORGANISER')$$);
SELECT expect_accept('a presentation in a draft report',
  $$INSERT INTO student_conference_participation (id, annual_report_id, event_name, event_start, event_end, participation_role)
    VALUES (902, 902, 'Конференција', DATE '2099-06-01', DATE '2099-06-02', 'PRESENTER')$$);
-- The guard refuses any row without an editable report before the foreign key is reached, so
-- the key is proven by what it does: it ties the entries to their report, which takes them along.
DELETE FROM doctoral_annual_report WHERE id = 902;
SELECT CASE WHEN NOT EXISTS (SELECT 1 FROM student_conference_participation WHERE id = 902)
            THEN 'PASS   a deleted report takes its conferences along   [student_conference_participation_annual_report_id_fkey]'
            ELSE 'FAIL   a deleted report left its conferences behind   [student_conference_participation_annual_report_id_fkey]' END;
