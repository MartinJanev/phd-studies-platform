-- Tests for V63__subject_change_request.sql (RC.13b). Run by SqlScriptTest on a fresh, fully
-- migrated database.
--
-- Art. 37(3)-(4): after enrollment a subject changes only on a молба the совет approves.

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

CREATE OR REPLACE FUNCTION expect_true(p_label text, p_ok boolean)
RETURNS text LANGUAGE sql AS $$
    SELECT CASE WHEN p_ok THEN 'PASS   ' ELSE 'FAIL   ' END || p_label;
$$;


-- An enrolled student (application 631) with two signed subjects, and one only accepted (632).
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES (631, 'T63', 'Тест', 'Test', 3, 180);
SET session_replication_role = replica;
INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on, submission_deadline,
                  preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
VALUES (631, '2097/2098', 'Конкурс', 'Call', 'DRAFT', DATE '2097-10-01', TIMESTAMPTZ '2097-04-30 23:59+02',
        TIMESTAMPTZ '2097-05-15 12:00+02', TIMESTAMPTZ '2097-05-25 23:59+02', TIMESTAMPTZ '2097-06-10 12:00+02',
        TIMESTAMPTZ '2097-09-15 23:59+02');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (631, 631, 631, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship, identity_document_type, identity_document_number)
VALUES (631, 'Марко', 'Н', 'm63@e.mk', DATE '1997-09-03', 'MK', 'NATIONAL_ID', '6301'),
       (632, 'Бојан', 'П', 'b63@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '6302');
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
VALUES (631, 631, 631, 'T63-001', 'ENROLLED',       TIMESTAMPTZ '2097-04-20 10:00+02', (SELECT min(id) FROM mentor)),
       (632, 632, 631, 'T63-002', 'FINAL_ACCEPTED', TIMESTAMPTZ '2097-04-20 10:00+02', NULL);
CREATE TEMP TABLE c AS SELECT id, row_number() OVER (ORDER BY id) AS n FROM course ORDER BY id LIMIT 4;
INSERT INTO student_course_enrolment (application_id, course_id, semester, academic_year, selected_by, signed_by, signed_at)
SELECT 631, id, 1, '2097/2098', 'mentor', 'mentor', TIMESTAMPTZ '2097-10-05 10:00+02' FROM c WHERE n IN (1, 2);
RESET session_replication_role;
INSERT INTO app_user (username, password_hash, full_name, email, role, mentor_id, active)
SELECT 'mentor63', 'x', 'Mentor', 'mentor63@e.mk', 'MENTOR', proposed_mentor_id, TRUE
  FROM application WHERE id = 631;

\echo ''
\echo '=================== subject_change_request_guard_tg: filing ==================='
SELECT expect_reject('subject_change_request_guard_tg: no молба before enrollment',
  $$INSERT INTO subject_change_request (application_id, requested_by_role, requested_by, rationale)
    VALUES (632, 'CANDIDATE', 'bojan', 'Промена')$$);
SELECT expect_reject('subject_change_request_guard_tg: a молба is filed undecided',
  $$INSERT INTO subject_change_request (application_id, requested_by_role, requested_by, rationale, decision, decided_by, decided_at, decision_rationale)
    VALUES (631, 'CANDIDATE', 'marko', 'Промена', 'APPROVED', 'sovet', now(), 'Да')$$);
SELECT expect_accept('subject_change_request_guard_tg: the student files one',
  $$INSERT INTO subject_change_request (id, application_id, requested_by_role, requested_by, rationale, fee_reference)
    VALUES (6301, 631, 'CANDIDATE', 'marko', 'Предметот повеќе не е поврзан со темата.', 'УПЛ-2098-17')$$);
SELECT expect_reject('subject_change_request_requester_ck: the dean does not file a молба',
  $$INSERT INTO subject_change_request (application_id, requested_by_role, requested_by, rationale)
    VALUES (631, 'DEAN', 'dekan', 'Промена')$$);
SELECT expect_reject('subject_change_request_role_fk: an unknown role',
  $$INSERT INTO subject_change_request (application_id, requested_by_role, requested_by, rationale)
    VALUES (631, 'NOBODY', 'x', 'Промена')$$);
SELECT expect_reject('subject_change_request_rationale_ck: a молба without a reason',
  $$INSERT INTO subject_change_request (application_id, requested_by_role, requested_by, rationale)
    VALUES (631, 'MENTOR', 'mentor', '  ')$$);
SELECT expect_reject('subject_change_request_application_fk: an unknown application',
  $$INSERT INTO subject_change_request (application_id, requested_by_role, requested_by, rationale)
    VALUES (999999, 'MENTOR', 'mentor', 'Промена')$$);

\echo ''
\echo '=================== subject_change_item_guard_tg ==================='
SELECT expect_reject('subject_change_item_guard_tg: dropping a subject the student does not have',
  $$INSERT INTO subject_change_request_item (request_id, course_id, action) SELECT 6301, id, 'DROP' FROM c WHERE n = 3$$);
SELECT expect_reject('subject_change_item_guard_tg: adding a subject the student already has',
  $$INSERT INTO subject_change_request_item (request_id, course_id, action) SELECT 6301, id, 'ADD' FROM c WHERE n = 1$$);
SELECT expect_reject('subject_change_item_guard_tg: carried out before approval',
  $$INSERT INTO subject_change_request_item (request_id, course_id, action, legacy_released_at) SELECT 6301, id, 'DROP', now() FROM c WHERE n = 1$$);
SELECT expect_accept('subject_change_item_guard_tg: drop one, add another',
  $$INSERT INTO subject_change_request_item (request_id, course_id, action) SELECT 6301, id, 'DROP' FROM c WHERE n = 1;
    INSERT INTO subject_change_request_item (request_id, course_id, action) SELECT 6301, id, 'ADD' FROM c WHERE n = 3$$);
SELECT expect_reject('subject_change_item_course_uq: the same subject twice',
  $$INSERT INTO subject_change_request_item (request_id, course_id, action) SELECT 6301, id, 'DROP' FROM c WHERE n = 1$$);
SELECT expect_reject('subject_change_item_action_ck: an unknown action',
  $$INSERT INTO subject_change_request_item (request_id, course_id, action) SELECT 6301, id, 'SWAP' FROM c WHERE n = 2$$);
SELECT expect_reject('subject_change_item_course_fk: an unknown subject',
  $$INSERT INTO subject_change_request_item (request_id, course_id, action) VALUES (6301, 999999, 'ADD')$$);
SELECT expect_reject('subject_change_item_request_fk: an unknown молба',
  $$INSERT INTO subject_change_request_item (request_id, course_id, action) SELECT 999999, id, 'ADD' FROM c WHERE n = 3$$);

\echo ''
\echo '=================== sce_unsign_after_enrollment_tg: frozen until the совет approves ==================='
SELECT expect_reject('sce_unsign_after_enrollment_tg: no withdrawal on a молба not yet decided',
  $$UPDATE student_course_enrolment SET signed_at = NULL, signed_by = NULL
     WHERE application_id = 631 AND course_id = (SELECT id FROM c WHERE n = 1)$$);

\echo ''
\echo '=================== subject_change_request_guard_tg: the decision ==================='
SET app.actor_role = 'COORDINATOR';
SELECT expect_reject('subject_change_request_guard_tg: the coordinator does not decide (Art. 37(4))',
  $$UPDATE subject_change_request SET decision = 'APPROVED', decided_by = 'koordinator', decided_at = now(),
         decision_rationale = 'Да' WHERE id = 6301$$);
SET app.actor_role = 'SP_COUNCIL';
SELECT expect_reject('subject_change_request_decision_shape_ck: a decision without its reasons',
  $$UPDATE subject_change_request SET decision = 'APPROVED', decided_by = 'sovet', decided_at = now() WHERE id = 6301$$);
SELECT expect_reject('subject_change_request_decision_ck: an unknown decision',
  $$UPDATE subject_change_request SET decision = 'MAYBE', decided_by = 'sovet', decided_at = now(),
         decision_rationale = 'Можеби' WHERE id = 6301$$);
SELECT expect_reject('subject_change_request_guard_tg: a filed молба is not rewritten',
  $$UPDATE subject_change_request SET rationale = 'Друго' WHERE id = 6301$$);
SELECT expect_accept('subject_change_request_guard_tg: the совет approves',
  $$UPDATE subject_change_request SET decision = 'APPROVED', decided_by = 'sovet', decided_at = now(),
         decision_rationale = 'Одобрено на седница.' WHERE id = 6301$$);
SELECT expect_reject('subject_change_request_guard_tg: the decision is final',
  $$UPDATE subject_change_request SET decision = 'REJECTED' WHERE id = 6301$$);
SELECT expect_reject('subject_change_request_guard_tg: a молба is never deleted',
  $$DELETE FROM subject_change_request WHERE id = 6301$$);
SELECT expect_reject('subject_change_item_guard_tg: a decided молба takes no more subjects',
  $$INSERT INTO subject_change_request_item (request_id, course_id, action) SELECT 6301, id, 'DROP' FROM c WHERE n = 2$$);
SELECT expect_reject('subject_change_item_guard_tg: nor loses one',
  $$DELETE FROM subject_change_request_item WHERE request_id = 6301$$);
RESET app.actor_role;

\echo ''
\echo '=================== sce_unsign_after_enrollment_tg: signatures stay frozen ==================='
SELECT expect_reject('sce_unsign_after_enrollment_tg: a subject the молба does not drop stays frozen',
  $$UPDATE student_course_enrolment SET signed_at = NULL, signed_by = NULL
     WHERE application_id = 631 AND course_id = (SELECT id FROM c WHERE n = 2)$$);
SELECT expect_reject('sce_unsign_after_enrollment_tg: approval does not allow standalone withdrawal',
  $$UPDATE student_course_enrolment SET signed_at = NULL, signed_by = NULL
     WHERE application_id = 631 AND course_id = (SELECT id FROM c WHERE n = 1)$$);
SELECT expect_true('approval alone does not say the course has been removed',
  (SELECT applied_at IS NULL FROM subject_change_request WHERE id = 6301));
SET session_replication_role = replica;
SELECT expect_reject('subject_change_item_carried_ck: the old signature release was only recorded for DROP',
  $$INSERT INTO subject_change_request_item (request_id, course_id, action, legacy_released_at) SELECT 6301, id, 'ADD', now() FROM c WHERE n = 2$$);
SELECT expect_reject('subject_change_request_applied_ck: the completion audit needs a mentor',
  $$UPDATE subject_change_request SET applied_at = now() WHERE id = 6301$$);
RESET session_replication_role;

\echo ''
\echo '=================== V67: the mentor applies the exact approved changes ==================='
SELECT expect_reject('sce_change_subject_selection_tg: the generic picker cannot add to a signed selection',
  $$INSERT INTO student_course_enrolment (application_id, course_id, semester, academic_year, selected_by)
    SELECT 631, id, 1, '2097/2098', 'mentor63' FROM c WHERE n = 3$$);
BEGIN;
SET LOCAL app.subject_change_request_id = '6301';
SELECT expect_reject('sce_change_subject_selection_tg: adding any replacement other than the approved ADD is refused',
  $$INSERT INTO student_course_enrolment (application_id, course_id, semester, academic_year, selected_by)
    SELECT 631, id, 1, '2097/2098', 'mentor63' FROM c WHERE n = 4$$);
SELECT expect_accept('sce_signed_not_deletable_trg: an approved DROP may remove the signed row',
  $$DELETE FROM student_course_enrolment WHERE application_id = 631 AND course_id = (SELECT id FROM c WHERE n = 1)$$);
SELECT expect_reject('subject_change_request_guard_tg: a partially changed selection is not complete',
  $$UPDATE subject_change_request SET applied_at = now(), applied_by = 'mentor63' WHERE id = 6301$$);
SET LOCAL app.subject_change_request_id = '';
SELECT expect_reject('sce_subject_change_completion_tg: a partial change fails the commit check',
  $$SET CONSTRAINTS sce_subject_change_completion_tg IMMEDIATE$$);
SET LOCAL app.subject_change_request_id = '6301';
SELECT expect_accept('sce_change_subject_selection_tg: the approved ADD is accepted',
  $$INSERT INTO student_course_enrolment (application_id, course_id, semester, academic_year, selected_by)
    SELECT 631, id, 1, '2097/2098', 'mentor63' FROM c WHERE n = 3$$);
SELECT expect_reject('subject_change_request_guard_tg: only the assigned mentor records completion',
  $$UPDATE subject_change_request SET applied_at = now(), applied_by = 'other' WHERE id = 6301$$);
SELECT expect_accept('subject_change_request_guard_tg: record the completed council decision',
  $$UPDATE subject_change_request SET applied_at = now(), applied_by = 'mentor63' WHERE id = 6301$$);
COMMIT;
SELECT expect_true('the approved drop is absent and the approved add is enrolled',
    EXISTS (SELECT 1 FROM student_course_enrolment WHERE application_id = 631 AND course_id = (SELECT id FROM c WHERE n = 3))
    AND NOT EXISTS (SELECT 1 FROM student_course_enrolment WHERE application_id = 631 AND course_id = (SELECT id FROM c WHERE n = 1)));
