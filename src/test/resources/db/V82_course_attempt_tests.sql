-- Tests for V82__course_attempt.sql (RC.17b, PSF-17): a course's attempts and grades. Only a
-- role in student_record_keeper records them; only a signed subject of a student who is studying
-- (or on hold, Art. 78(2)) is attempted; attempt n + 1 follows a NOT_COMPLETED attempt n in a
-- later semester (Art. 74(2)); a decided attempt is frozen. Run by SqlScriptTest on a fresh, fully
-- migrated database.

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

CREATE OR REPLACE FUNCTION expect_constraint(p_name text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
DECLARE
    v_name text;
BEGIN
    EXECUTE p_sql;
    RETURN 'FAIL   ' || p_name || '   <-- ACCEPTED but must be REJECTED';
EXCEPTION WHEN integrity_constraint_violation THEN
    GET STACKED DIAGNOSTICS v_name = CONSTRAINT_NAME;
    IF v_name = p_name THEN
        RETURN 'PASS   ' || p_name;
    END IF;
    RETURN 'FAIL   ' || p_name || '   <-- wrong constraint (' || v_name || ')';
END; $$;

-- ---------------------------------------------------------------- seed
-- Марија studies (semester I), Никола is interrupted, Олга is on hold. Placed with the admission,
-- enrollment and subject gates off.
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
    (811, 'T81', 'Тест', 'Test', 3, 180);
INSERT INTO professor (id, first_name, last_name, email, title) VALUES
    (811, 'Ана', 'Ментор', 'a81@finki.mk', 'проф. д-р');
INSERT INTO mentor (id, professor_id) VALUES (811, 811);
INSERT INTO course (id, code, name, ects, catalogue, mandatory, semester_min, semester_max) VALUES
    (8101, 'T81-1', 'Етика', 3, 'CORE', TRUE, 1, 1),
    (8102, 'T81-2', 'Методологија', 3, 'CORE', TRUE, 1, 1),
    (8103, 'T81-3', 'Напреден предмет', 6, 'KNI', FALSE, 1, 2);
SET session_replication_role = replica;
INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on, submission_deadline,
                  preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
VALUES (811, '2097/2098', 'Конкурс', 'Call', 'DRAFT', DATE '2097-10-01', TIMESTAMPTZ '2097-04-30 23:59+02',
        TIMESTAMPTZ '2097-05-15 12:00+02', TIMESTAMPTZ '2097-05-25 23:59+02', TIMESTAMPTZ '2097-06-10 12:00+02',
        TIMESTAMPTZ '2097-09-15 23:59+02');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (811, 811, 811, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship, identity_document_type, identity_document_number)
VALUES (811, 'Марија', 'С', 'm81@e.mk', DATE '1997-09-03', 'MK', 'NATIONAL_ID', '8101'),
       (812, 'Никола', 'Т', 'n81@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '8102'),
       (813, 'Олга', 'У', 'o81@e.mk', DATE '1996-01-01', 'MK', 'NATIONAL_ID', '8103');
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
VALUES (811, 811, 811, 'T81-001', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00+02', 811),
       (812, 812, 811, 'T81-002', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00+02', 811),
       (813, 813, 811, 'T81-003', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00+02', 811);
INSERT INTO doctoral_student (id, application_id, matriculation_number, current_semester, academic_status) VALUES
    (811, 811, 'M-T81-1', 1, 'ENROLLED_DOCTORAL'),
    (812, 812, 'M-T81-2', 1, 'INTERRUPTED'),
    (813, 813, 'M-T81-3', 1, 'ON_HOLD');
INSERT INTO student_course_enrolment (id, application_id, course_id, semester, academic_year, selected_by, signed_by, signed_at) VALUES
    (8101, 811, 8101, 1, '2097/2098', 'ment81', 'ment81', now()),
    (8102, 811, 8102, 1, '2097/2098', 'ment81', NULL, NULL),
    (8103, 812, 8101, 1, '2097/2098', 'ment81', 'ment81', now()),
    (8104, 813, 8101, 1, '2097/2098', 'ment81', 'ment81', now()),
    (8105, 811, 8103, 2, '2097/2098', 'ment81', 'ment81', now());
RESET session_replication_role;

-- ---------------------------------------------------------------- who records, and what
SET app.actor_user = 'sluzba81';
SET app.actor_role = 'COORDINATOR';
SELECT expect_constraint('course_attempt_recorder',
  $$INSERT INTO course_attempt (enrolment_id) VALUES (8101)$$);

SET app.actor_role = 'ADMIN_OFFICE';
SELECT expect_constraint('course_attempt_enrolment',
  $$INSERT INTO course_attempt (enrolment_id) VALUES (8102)$$);
SELECT expect_constraint('course_attempt_enrolment',
  $$INSERT INTO course_attempt (enrolment_id) VALUES (8103)$$);
SELECT expect_accept('course_attempt_guard_tg: a student on hold may sit an exam (Art. 78(2))',
  $$INSERT INTO course_attempt (enrolment_id, outcome, grade, record_ref) VALUES (8104, 'PASSED', 8, 'ЗАП-1')$$);
SELECT expect_true('course_attempt_guard_tg snapshots the course''s ECTS on a pass, and stamps the decision',
  (SELECT ects_earned = 3 AND decided_by = 'sluzba81' AND decided_role = 'ADMIN_OFFICE' AND decided_at IS NOT NULL
          AND attempt_no = 1 AND study_semester = 1 AND created_by = 'sluzba81'
     FROM course_attempt WHERE enrolment_id = 8104));

-- ---------------------------------------------------------------- attempt 1: enrolled, then not completed
SELECT expect_accept('course_attempt_guard_tg: the first attempt runs in the subject''s semester',
  $$INSERT INTO course_attempt (enrolment_id, attempt_no, study_semester, ects_earned) VALUES (8101, 7, 5, 99)$$);
SELECT expect_true('course_attempt_guard_tg numbers it 1 in semester I, whatever the caller sent',
  (SELECT attempt_no = 1 AND study_semester = 1 AND outcome = 'ENROLLED' AND ects_earned IS NULL
     FROM course_attempt WHERE enrolment_id = 8101));
SELECT expect_constraint('course_attempt_sequence',
  $$INSERT INTO course_attempt (enrolment_id) VALUES (8101)$$);
SELECT expect_constraint('course_attempt_decided_ck',
  $$UPDATE course_attempt SET outcome = 'PASSED', grade = 9 WHERE enrolment_id = 8101$$);
SELECT expect_constraint('course_attempt_grade_ck',
  $$UPDATE course_attempt SET outcome = 'PASSED', grade = 5, record_ref = 'ЗАП-2' WHERE enrolment_id = 8101$$);
SELECT expect_constraint('course_attempt_passed_ck',
  $$UPDATE course_attempt SET outcome = 'NOT_COMPLETED', grade = 7, record_ref = 'ЗАП-2' WHERE enrolment_id = 8101$$);
SELECT expect_constraint('course_attempt_outcome_ck',
  $$UPDATE course_attempt SET outcome = 'LOST', record_ref = 'ЗАП-2' WHERE enrolment_id = 8101$$);
SELECT expect_accept('course_attempt_guard_tg: the служба records that it was not completed',
  $$UPDATE course_attempt SET outcome = 'NOT_COMPLETED', record_ref = 'ЗАП-2' WHERE enrolment_id = 8101$$);

-- ---------------------------------------------------------------- a decided attempt is frozen
SELECT expect_constraint('course_attempt_frozen',
  $$UPDATE course_attempt SET outcome = 'PASSED', grade = 9 WHERE enrolment_id = 8101$$);
SELECT expect_constraint('course_attempt_frozen',
  $$DELETE FROM course_attempt WHERE enrolment_id = 8101$$);
SELECT expect_constraint('course_attempt_frozen',
  $$UPDATE course_attempt SET record_ref = 'other' WHERE enrolment_id = 8104$$);

-- ---------------------------------------------------------------- attempt 2: re-enrolled the next semester
SELECT expect_constraint('course_attempt_sequence',
  $$INSERT INTO course_attempt (enrolment_id) VALUES (8101)$$);
SET session_replication_role = replica;
UPDATE doctoral_student SET current_semester = 2 WHERE id = 811;
RESET session_replication_role;
SELECT expect_accept('course_attempt_guard_tg: re-enrolled in a later semester (Art. 74(2))',
  $$INSERT INTO course_attempt (enrolment_id) VALUES (8101)$$);
SELECT expect_true('the re-enrolment is attempt 2 in the student''s current semester',
  (SELECT study_semester = 2 FROM course_attempt WHERE enrolment_id = 8101 AND attempt_no = 2));
SELECT expect_accept('course_attempt_guard_tg: attempt 2 passes with a grade',
  $$UPDATE course_attempt SET outcome = 'PASSED', grade = 10, record_ref = 'ЗАП-3', ects_earned = 50
     WHERE enrolment_id = 8101 AND attempt_no = 2$$);
SELECT expect_true('a pass earns the course''s ECTS, not what the caller sent',
  (SELECT ects_earned = 3 FROM course_attempt WHERE enrolment_id = 8101 AND attempt_no = 2));
SET session_replication_role = replica;
UPDATE doctoral_student SET current_semester = 3 WHERE id = 811;
RESET session_replication_role;
SELECT expect_constraint('course_attempt_sequence',
  $$INSERT INTO course_attempt (enrolment_id) VALUES (8101)$$);

-- ---------------------------------------------------------------- the subject keeps its history
SELECT expect_constraint('course_attempt_enrolment_fk',
  $$ALTER TABLE student_course_enrolment DISABLE TRIGGER USER;
    DELETE FROM student_course_enrolment WHERE id = 8101$$);
SET app.admin_override = 'true';
SELECT expect_accept('course_attempt_guard_tg: app.admin_override corrects a recorded result',
  $$UPDATE course_attempt SET grade = 9 WHERE enrolment_id = 8101 AND attempt_no = 2$$);
RESET app.admin_override;

-- ---------------------------------------------------------------- the plain constraints
SELECT expect_constraint('course_attempt_enrolment_fk',
  $$ALTER TABLE course_attempt DISABLE TRIGGER course_attempt_guard_tg;
    INSERT INTO course_attempt (enrolment_id, attempt_no, study_semester, created_by) VALUES (999999, 1, 1, 'x')$$);
SELECT expect_constraint('course_attempt_no_uq',
  $$ALTER TABLE course_attempt DISABLE TRIGGER course_attempt_guard_tg;
    INSERT INTO course_attempt (enrolment_id, attempt_no, study_semester, created_by) VALUES (8101, 1, 1, 'x')$$);
SELECT expect_constraint('course_attempt_no_ck',
  $$ALTER TABLE course_attempt DISABLE TRIGGER course_attempt_guard_tg;
    INSERT INTO course_attempt (enrolment_id, attempt_no, study_semester, created_by) VALUES (8105, 0, 1, 'x')$$);
SELECT expect_constraint('course_attempt_semester_ck',
  $$ALTER TABLE course_attempt DISABLE TRIGGER course_attempt_guard_tg;
    INSERT INTO course_attempt (enrolment_id, attempt_no, study_semester, created_by) VALUES (8105, 1, 7, 'x')$$);
SELECT expect_constraint('course_attempt_decided_role_fk',
  $$ALTER TABLE course_attempt DISABLE TRIGGER course_attempt_guard_tg;
    INSERT INTO course_attempt (enrolment_id, attempt_no, study_semester, created_by, outcome, record_ref,
                                decided_by, decided_role, decided_at)
    VALUES (8105, 1, 2, 'x', 'NOT_COMPLETED', 'ЗАП', 'x', 'NOBODY', now())$$);
