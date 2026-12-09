-- Constraint tests for V4__eligibility_evaluation.sql. Fresh DB, V1..V4 applied.
-- The DB records and constrains evaluations; it does not compute U1–U5 (that is Java).
-- These tests exercise the integrity constraints and the advisory view.

CREATE OR REPLACE FUNCTION expect_reject(p_label text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
    BEGIN EXECUTE p_sql; EXCEPTION WHEN others THEN IF SQLSTATE LIKE '42%' THEN RETURN 'FAIL   ' || p_label || '   <-- the test SQL itself is broken (' || SQLERRM || ')'; END IF; RETURN 'PASS   ' || p_label; END;
    RETURN 'FAIL   ' || p_label || '   <-- ACCEPTED but must be REJECTED';
END; $$;

CREATE OR REPLACE FUNCTION expect_accept(p_label text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
    BEGIN EXECUTE p_sql; EXCEPTION WHEN others THEN
        RETURN 'FAIL   ' || p_label || '   <-- REJECTED (' || SQLERRM || ')'; END;
    RETURN 'PASS   ' || p_label;
END; $$;

-- ---------------------------------------------------------------- seed
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
  (1, 'INF', 'Информатика', 'Informatics', 3, 180),
  (2, 'KNI', 'Компјутерски науки', 'CS', 3, 180);
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline, selection_criteria)
VALUES (1, '2026/2027', 'Конкурс', 'Call', 'PUBLISHED', DATE '2026-03-01', DATE '2026-10-01',
        TIMESTAMPTZ '2026-04-30 23:59+02', TIMESTAMPTZ '2026-05-15 12:00+02', TIMESTAMPTZ '2026-05-25 23:59+02',
        TIMESTAMPTZ '2026-06-10 12:00+02', TIMESTAMPTZ '2026-09-15 23:59+02', 'Просек и релевантност на истражувачкиот интерес.');
-- csp 1 (INF) GRANTS the 7.50 exception; csp 2 (KNI) does NOT.
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, gpa_min_exception, english_level_min,
                                gpa_exception_conditions) VALUES
  (1, 1, 1, 10, 60000, 300, 360, 8.00, 7.50, 'B2', 'Објавен научен труд од областа.'),
  (2, 1, 2, 10, 60000, 300, 360, 8.00, NULL, 'B2', NULL);
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
SELECT g, 'C'||g, 'T', 'c'||g||'@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '9'||g FROM generate_series(1,4) g;
SELECT setval(pg_get_serial_sequence('candidate','id'), 4);
-- app1,app2,app3 on INF (exception granted); app4 on KNI (no exception)
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at) VALUES
  (1, 1, 1, 'INF-0001', 'UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2026-04-20 10:00+02'),
  (2, 2, 1, 'INF-0002', 'UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2026-04-20 10:00+02'),
  (3, 3, 1, 'INF-0003', 'UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2026-04-20 10:00+02'),
  (4, 4, 2, 'KNI-0001', 'UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2026-04-20 10:00+02');
SELECT setval(pg_get_serial_sequence('application','id'), 4);
-- prior education for app1: cycle I 7.90 + cycle II 9.10 (the Art 21 case)
INSERT INTO prior_education (application_id, kind, institution, program_name, ects, gpa, taught_in_english, completed_on) VALUES
  (1, 'FIRST_CYCLE',  'ФИНКИ', 'Inf', 180, 7.90, false, DATE '2020-06-01'),
  (1, 'SECOND_CYCLE', 'ФИНКИ', 'Inf', 120, 9.10, true,  DATE '2022-06-01');

\echo ''
\echo '=================== per-condition result constraints ==================='
SELECT expect_reject('NOT_MET without a reason rejected (invariant 5)',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_by, evaluated_at)
    VALUES (1,'U1','NOT_MET','sovet','2026-05-01 10:00+02')$$);
SELECT expect_accept('NOT_MET with a reason accepted',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, reason_code, evaluated_by, evaluated_at)
    VALUES (2,'U1','NOT_MET','INSUFFICIENT_ECTS','sovet','2026-05-01 10:00+02')$$);
SELECT expect_reject('reason on a MET result rejected (reason iff NOT_MET)',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, reason_code, evaluated_by, evaluated_at)
    VALUES (3,'U1','MET','INSUFFICIENT_ECTS','sovet','2026-05-01 10:00+02')$$);
SELECT expect_reject('MET_WITH_EXCEPTION on U1 rejected (exception is U2 only)',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_by, evaluated_at)
    VALUES (3,'U1','MET_WITH_EXCEPTION','sovet','2026-05-01 10:00+02')$$);
SELECT expect_reject('PENDING with a timestamp rejected',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_at)
    VALUES (3,'U3','PENDING','2026-05-01 10:00+02')$$);
SELECT expect_accept('PENDING with no evaluator/timestamp accepted (e.g. U4 awaiting council)',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome)
    VALUES (3,'U4','PENDING')$$);
SELECT expect_reject('duplicate condition per application rejected',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome)
    VALUES (3,'U4','PENDING')$$);

\echo ''
\echo '=================== Art 21 exception only where the programme grants it ==================='
-- app4 is on KNI, which has gpa_min_exception = NULL
SELECT expect_reject('U2 MET_WITH_EXCEPTION on a programme with no exception rejected (Art 21)',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_by, evaluated_at)
    VALUES (4,'U2','MET_WITH_EXCEPTION','sovet','2026-05-01 10:00+02')$$);
-- app1 is on INF, which grants it
SELECT expect_accept('U2 MET_WITH_EXCEPTION on a programme that grants it accepted',
  $$INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_by, evaluated_at)
    VALUES (1,'U2','MET_WITH_EXCEPTION','sovet','2026-05-01 10:00+02')$$);

\echo ''
\echo '=================== overall outcome must agree with per-condition results ==================='
-- Since V38 a decision does not sit beside an undecided status: the outcome is recorded with
-- the move away from the gate, as AcademicReviewService.decide does. The rejections below
-- are still V4's — they fail before anything is moved.
SET app.actor_role='SP_COUNCIL'; SET app.actor_user='sovet';
-- app1: give it a full set — U2 by exception (already), U1/U3/U4/U5 all MET
INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_by, evaluated_at) VALUES
  (1,'U1','MET','sovet','2026-05-01 10:00+02'),
  (1,'U3','MET','sovet','2026-05-01 10:00+02'),
  (1,'U4','MET','sovet','2026-05-01 10:00+02'),
  (1,'U5','MET','sovet','2026-05-01 10:00+02');
SELECT expect_reject('eligibility_outcome set without evaluator/date rejected (CHECK)',
  $$UPDATE application SET eligibility_outcome='ELIGIBLE_WITH_EXCEPTION' WHERE id=1$$);
SELECT expect_reject('plain ELIGIBLE while a MET_WITH_EXCEPTION exists rejected',
  $$UPDATE application SET eligibility_outcome='ELIGIBLE', eligibility_evaluated_by='sovet', eligibility_evaluated_at='2026-05-02 10:00+02' WHERE id=1$$);
SELECT expect_accept('ELIGIBLE_WITH_EXCEPTION with all five met (U2 by exception) accepted',
  $$UPDATE application SET status='ELIGIBLE', eligibility_outcome='ELIGIBLE_WITH_EXCEPTION', eligibility_evaluated_by='sovet', eligibility_evaluated_at='2026-05-02 10:00+02' WHERE id=1$$);

-- app3 has a PENDING U4 → cannot be ELIGIBLE yet
INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_by, evaluated_at) VALUES
  (3,'U1','MET','sovet','2026-05-01 10:00+02'),
  (3,'U2','MET','sovet','2026-05-01 10:00+02'),
  (3,'U3','MET','sovet','2026-05-01 10:00+02'),
  (3,'U5','MET','sovet','2026-05-01 10:00+02');
SELECT expect_reject('ELIGIBLE with a PENDING condition rejected (needs all five decided)',
  $$UPDATE application SET eligibility_outcome='ELIGIBLE', eligibility_evaluated_by='sovet', eligibility_evaluated_at='2026-05-02 10:00+02' WHERE id=3$$);
SELECT expect_reject('INELIGIBLE with nothing failing rejected',
  $$UPDATE application SET eligibility_outcome='INELIGIBLE', eligibility_evaluated_by='sovet', eligibility_evaluated_at='2026-05-02 10:00+02' WHERE id=3$$);
-- decide U4 → now all MET → plain ELIGIBLE ok
UPDATE application_condition_result SET outcome='MET', evaluated_by='sovet', evaluated_at='2026-05-02 10:00+02'
  WHERE application_id=3 AND condition_code='U4';
SELECT expect_accept('ELIGIBLE once all five are MET accepted',
  $$UPDATE application SET status='ELIGIBLE', eligibility_outcome='ELIGIBLE', eligibility_evaluated_by='sovet', eligibility_evaluated_at='2026-05-02 10:00+02' WHERE id=3$$);

-- app2 has U1 NOT_MET
SELECT expect_reject('ELIGIBLE while a condition is NOT_MET rejected',
  $$UPDATE application SET eligibility_outcome='ELIGIBLE', eligibility_evaluated_by='sovet', eligibility_evaluated_at='2026-05-02 10:00+02' WHERE id=2$$);
SET app.transition_reason='INSUFFICIENT_ECTS';   -- T6 requires a structured reason (V2)
SELECT expect_accept('INELIGIBLE with a NOT_MET condition accepted',
  $$UPDATE application SET status='INELIGIBLE', eligibility_outcome='INELIGIBLE', eligibility_evaluated_by='sovet', eligibility_evaluated_at='2026-05-02 10:00+02' WHERE id=2$$);
RESET app.transition_reason;

\echo ''
\echo '=================== advisory view: Art 21 збирно vs посебно ==================='
-- app1: cycle I 7.90 + II 9.10 -> ECTS 300 (>=300 ok), worst GPA 7.90 (< 8.00 fails plain,
-- but >= 7.50 so eligible by exception on INF), english-by-diploma true.
SELECT ects_total, meets_u1_ects, gpa_worst_cycle, meets_u2, meets_u2_by_exception, u3_english_by_diploma
FROM application_eligibility_computed WHERE application_id = 1;
