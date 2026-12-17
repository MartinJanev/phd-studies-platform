-- Tests for V81__student_payment.sql (PSF-74): a confirmed payment in the student file. Only a
-- role in student_record_keeper records one, the database stamps who did, and a recorded payment
-- is never edited or deleted except through app.admin_override. Run by SqlScriptTest on a fresh,
-- fully migrated database. Payment dates are in the past on purpose: a payment cannot be dated
-- in the future, and a past date does not rot.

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
-- One enrolled student, placed with the admission and enrollment gates off.
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
    (801, 'T80', 'Тест', 'Test', 3, 180);
INSERT INTO professor (id, first_name, last_name, email, title) VALUES
    (801, 'Ана', 'Ментор', 'a80@finki.mk', 'проф. д-р');
INSERT INTO mentor (id, professor_id) VALUES (801, 801);
SET session_replication_role = replica;
INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on, submission_deadline,
                  preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
VALUES (801, '2097/2098', 'Конкурс', 'Call', 'DRAFT', DATE '2097-10-01', TIMESTAMPTZ '2097-04-30 23:59+02',
        TIMESTAMPTZ '2097-05-15 12:00+02', TIMESTAMPTZ '2097-05-25 23:59+02', TIMESTAMPTZ '2097-06-10 12:00+02',
        TIMESTAMPTZ '2097-09-15 23:59+02');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (801, 801, 801, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship, identity_document_type, identity_document_number)
VALUES (801, 'Марија', 'С', 'm80@e.mk', DATE '1997-09-03', 'MK', 'NATIONAL_ID', '8001');
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
VALUES (801, 801, 801, 'T80-001', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00+02', 801);
INSERT INTO doctoral_student (id, application_id, matriculation_number, current_semester) VALUES (801, 801, 'M-T80-1', 1);
RESET session_replication_role;

-- ---------------------------------------------------------------- who records
SET app.actor_user = 'sluzba80';
SET app.actor_role = 'COORDINATOR';
SELECT expect_constraint('student_payment_recorder',
  $$INSERT INTO student_payment (doctoral_student_id, purpose, semester, amount, paid_on, reference)
    VALUES (801, 'SEMESTER_FEE', 1, 30000, DATE '2026-10-01', 'UP-1')$$);
RESET app.actor_role;
SELECT expect_constraint('student_payment_recorder',
  $$INSERT INTO student_payment (doctoral_student_id, purpose, semester, amount, paid_on, reference)
    VALUES (801, 'SEMESTER_FEE', 1, 30000, DATE '2026-10-01', 'UP-1')$$);

SET app.actor_role = 'ADMIN_OFFICE';
SELECT expect_accept('student_payment_guard_tg: the служба records a confirmed semester fee',
  $$INSERT INTO student_payment (id, doctoral_student_id, purpose, semester, amount, paid_on, reference, recorded_by, recorded_role)
    OVERRIDING SYSTEM VALUE VALUES (8001, 801, 'SEMESTER_FEE', 1, 30000, DATE '2026-10-01', 'UP-1', 'someone-else', 'DEAN')$$);
SELECT expect_true('student_payment_guard_tg stamps the account and the acting role, not what the caller sent',
  (SELECT recorded_by = 'sluzba80' AND recorded_role = 'ADMIN_OFFICE' AND currency = 'MKD'
     FROM student_payment WHERE id = 8001));
SELECT expect_accept('another paid item, described, with no semester',
  $$INSERT INTO student_payment (doctoral_student_id, purpose, description, amount, currency, paid_on, reference)
    VALUES (801, 'OTHER', 'Пријава на тема', 1500, 'EUR', DATE '2026-11-02', 'UP-2')$$);

SELECT expect_constraint('student_payment_paid_on',
  $$INSERT INTO student_payment (doctoral_student_id, purpose, semester, amount, paid_on, reference)
    VALUES (801, 'SEMESTER_FEE', 2, 30000, current_date + 1, 'UP-3')$$);

-- ---------------------------------------------------------------- what a payment is
SELECT expect_constraint('student_payment_purpose_ck',
  $$INSERT INTO student_payment (doctoral_student_id, purpose, semester, amount, paid_on, reference)
    VALUES (801, 'DONATION', 1, 10, DATE '2026-10-01', 'UP-4')$$);
SELECT expect_constraint('student_payment_semester_ck',
  $$INSERT INTO student_payment (doctoral_student_id, purpose, semester, amount, paid_on, reference)
    VALUES (801, 'SEMESTER_FEE', 7, 10, DATE '2026-10-01', 'UP-4')$$);
SELECT expect_constraint('student_payment_what_ck',
  $$INSERT INTO student_payment (doctoral_student_id, purpose, amount, paid_on, reference)
    VALUES (801, 'SEMESTER_FEE', 10, DATE '2026-10-01', 'UP-4')$$);
SELECT expect_constraint('student_payment_what_ck',
  $$INSERT INTO student_payment (doctoral_student_id, purpose, description, amount, paid_on, reference)
    VALUES (801, 'OTHER', '   ', 10, DATE '2026-10-01', 'UP-4')$$);
SELECT expect_constraint('student_payment_amount_ck',
  $$INSERT INTO student_payment (doctoral_student_id, purpose, semester, amount, paid_on, reference)
    VALUES (801, 'SEMESTER_FEE', 1, 0, DATE '2026-10-01', 'UP-4')$$);
SELECT expect_constraint('student_payment_currency_ck',
  $$INSERT INTO student_payment (doctoral_student_id, purpose, semester, amount, currency, paid_on, reference)
    VALUES (801, 'SEMESTER_FEE', 1, 10, 'den', DATE '2026-10-01', 'UP-4')$$);
SELECT expect_constraint('student_payment_reference_ck',
  $$INSERT INTO student_payment (doctoral_student_id, purpose, semester, amount, paid_on, reference)
    VALUES (801, 'SEMESTER_FEE', 1, 10, DATE '2026-10-01', ' ')$$);
SELECT expect_constraint('student_payment_reference_uq',
  $$INSERT INTO student_payment (doctoral_student_id, purpose, semester, amount, paid_on, reference)
    VALUES (801, 'SEMESTER_FEE', 1, 10, DATE '2026-10-01', 'UP-1')$$);
SELECT expect_constraint('student_payment_student_fk',
  $$INSERT INTO student_payment (doctoral_student_id, purpose, semester, amount, paid_on, reference)
    VALUES (999999, 'SEMESTER_FEE', 1, 10, DATE '2026-10-01', 'UP-5')$$);
SELECT expect_constraint('student_payment_role_fk',
  $$ALTER TABLE student_payment DISABLE TRIGGER student_payment_guard_tg;
    INSERT INTO student_payment (doctoral_student_id, purpose, semester, amount, paid_on, reference, recorded_by, recorded_role)
    VALUES (801, 'SEMESTER_FEE', 1, 10, DATE '2026-10-01', 'UP-6', 'x', 'NOBODY')$$);
SELECT expect_constraint('student_record_keeper_role_fk',
  $$INSERT INTO student_record_keeper (record, actor_role) VALUES ('PAYMENT', 'NOBODY')$$);

-- ---------------------------------------------------------------- a recorded payment stays
SELECT expect_constraint('student_payment_immutable',
  $$UPDATE student_payment SET amount = 1 WHERE id = 8001$$);
SELECT expect_constraint('student_payment_immutable',
  $$DELETE FROM student_payment WHERE id = 8001$$);
SELECT expect_constraint('student_payment_student_fk',
  $$DELETE FROM doctoral_student WHERE id = 801$$);
SET app.admin_override = 'true';
SELECT expect_accept('student_payment_guard_tg: app.admin_override corrects a mistyped payment',
  $$UPDATE student_payment SET amount = 31000 WHERE id = 8001$$);
RESET app.admin_override;
SELECT expect_true('the corrected amount stays', (SELECT amount = 31000 FROM student_payment WHERE id = 8001));
