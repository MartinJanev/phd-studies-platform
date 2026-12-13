-- H.3b: every constraint and trigger of V4__eligibility_evaluation.sql, each named by the
-- check that proves it fires. Run by SqlScriptTest on a fresh, fully migrated database.
--
-- V4_eligibility_tests.sql already exercises these rules; it does not say WHICH rule refused,
-- so a check there could pass on the wrong rejection. Every rejection below is asserted to
-- come from the named constraint (or, for a trigger, from the trigger's own function).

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
-- csp 901 grants the 7.50 exception (Art. 21); csp 902 does not.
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
                                ects_min, ects_min_integrated, gpa_min, gpa_min_exception,
                                english_level_min, gpa_exception_conditions) VALUES
  (901, 901, 901, 10, 60000, 300, 360, 8.00, 7.50, 'B2', 'Објавен научен труд.'),
  (902, 901, 902, 10, 60000, 300, 360, 8.00, NULL, 'B2', NULL);
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
SELECT g, 'C' || g, 'T', 'h3b' || g || '@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', 'H3B' || g
  FROM generate_series(901, 904) g;
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at) VALUES
  (901, 901, 901, 'H3B-0901', 'UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2026-04-20 10:00+02'),
  (902, 902, 902, 'H3B-0902', 'UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2026-04-20 10:00+02'),
  (903, 903, 901, 'H3B-0903', 'UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2026-04-20 10:00+02'),
  (904, 904, 901, 'H3B-0904', 'UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2026-04-20 10:00+02');
-- 904 has all five conditions MET, so application_eligibility_consistency_tg (a BEFORE trigger,
-- which runs before any CHECK) lets an outcome through and only the CHECKs are left to refuse it.
INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_by, evaluated_at)
SELECT 904, code, 'MET', 'sovet', now() FROM eligibility_condition;

\echo ''
\echo '=================== eligibility_condition ==================='
SELECT expect_rejected_by('a condition fails with a reason that exists',
  'eligibility_condition_reason_fk',
  $$INSERT INTO eligibility_condition (code, auto_evaluable, failure_reason_code, description)
    VALUES ('U9', FALSE, 'NO_SUCH_REASON', 'x')$$);

\echo ''
\echo '=================== application_condition_result: keys ==================='
SELECT expect_rejected_by('a result belongs to an application that exists',
  'acr_application_fk',
  $$INSERT INTO application_condition_result (application_id, condition_code) VALUES (999999, 'U1')$$);
SELECT expect_rejected_by('a result is for one of U1–U5',
  'acr_condition_fk',
  $$INSERT INTO application_condition_result (application_id, condition_code) VALUES (901, 'U9')$$);
SELECT expect_rejected_by('a NOT_MET reason is a known reason code',
  'acr_reason_fk',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, reason_code,
                                              evaluated_by, evaluated_at)
    VALUES (901, 'U1', 'NOT_MET', 'NO_SUCH_REASON', 'sovet', now())$$);
SELECT expect_accept('one PENDING U4 for an application',
  $$INSERT INTO application_condition_result (application_id, condition_code) VALUES (901, 'U4')$$);
SELECT expect_rejected_by('one result per condition and application',
  'acr_app_condition_uq',
  $$INSERT INTO application_condition_result (application_id, condition_code) VALUES (901, 'U4')$$);

\echo ''
\echo '=================== application_condition_result: shape ==================='
SELECT expect_rejected_by('the outcome is one of MET / MET_WITH_EXCEPTION / NOT_MET / PENDING',
  'acr_outcome_ck',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_by, evaluated_at)
    VALUES (901, 'U1', 'MAYBE', 'sovet', now())$$);
SELECT expect_rejected_by('the 7.50 exception is U2''s alone (Art. 21)',
  'acr_exception_only_u2_ck',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_by, evaluated_at)
    VALUES (901, 'U3', 'MET_WITH_EXCEPTION', 'sovet', now())$$);
SELECT expect_rejected_by('NOT_MET carries a structured reason (invariant 5)',
  'acr_reason_iff_not_met_ck',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_by, evaluated_at)
    VALUES (901, 'U1', 'NOT_MET', 'sovet', now())$$);
SELECT expect_rejected_by('and nothing else does',
  'acr_reason_iff_not_met_ck',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, reason_code,
                                              evaluated_by, evaluated_at)
    VALUES (901, 'U1', 'MET', 'INSUFFICIENT_ECTS', 'sovet', now())$$);
SELECT expect_rejected_by('a decided result has a timestamp',
  'acr_pending_shape_ck',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome)
    VALUES (901, 'U1', 'MET')$$);
SELECT expect_rejected_by('a PENDING result has none',
  'acr_pending_shape_ck',
  $$INSERT INTO application_condition_result (application_id, condition_code, evaluated_by, evaluated_at)
    VALUES (901, 'U1', 'sovet', now())$$);
SELECT expect_rejected_by('a timestamp comes with the evaluator (audit trail)',
  'acr_evaluator_ck',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_at)
    VALUES (901, 'U1', 'MET', now())$$);

\echo ''
\echo '=================== acr_exception_granted_tg: only where the programme grants it ==================='
SELECT expect_rejected_by('U2 by exception on a programme with no exception (Art. 21)',
  'acr_exception_granted_tg',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_by, evaluated_at)
    VALUES (902, 'U2', 'MET_WITH_EXCEPTION', 'sovet', now())$$);
INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_by, evaluated_at)
VALUES (902, 'U2', 'MET', 'sovet', now());
SELECT expect_rejected_by('nor by changing a MET into one afterwards',
  'acr_exception_granted_tg',
  $$UPDATE application_condition_result SET outcome = 'MET_WITH_EXCEPTION'
     WHERE application_id = 902 AND condition_code = 'U2'$$);
SELECT expect_accept('U2 by exception where the programme grants it',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_by, evaluated_at)
    VALUES (901, 'U2', 'MET_WITH_EXCEPTION', 'sovet', now())$$);

\echo ''
\echo '=================== application: the overall outcome ==================='
SET app.actor_role = 'SP_COUNCIL'; SET app.actor_user = 'sovet';
SELECT expect_rejected_by('the outcome is ELIGIBLE / ELIGIBLE_WITH_EXCEPTION / INELIGIBLE',
  'application_eligibility_outcome_ck',
  $$UPDATE application SET eligibility_outcome = 'PROBABLY', eligibility_evaluated_by = 'sovet',
                           eligibility_evaluated_at = now() WHERE id = 904$$);
SELECT expect_rejected_by('an outcome names who decided it and when',
  'application_eligibility_evaluated_ck',
  $$UPDATE application SET eligibility_outcome = 'ELIGIBLE' WHERE id = 904$$);
-- 903 has no result at all: neither outcome agrees with that.
SELECT expect_rejected_by('INELIGIBLE needs a NOT_MET condition',
  'application_eligibility_consistency_tg',
  $$UPDATE application SET eligibility_outcome = 'INELIGIBLE', eligibility_evaluated_by = 'sovet',
                           eligibility_evaluated_at = now() WHERE id = 903$$);
SELECT expect_rejected_by('ELIGIBLE needs all five decided and met',
  'application_eligibility_consistency_tg',
  $$UPDATE application SET eligibility_outcome = 'ELIGIBLE', eligibility_evaluated_by = 'sovet',
                           eligibility_evaluated_at = now() WHERE id = 903$$);
RESET app.actor_role; RESET app.actor_user;
