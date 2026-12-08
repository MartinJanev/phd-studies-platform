-- Tests for V29__prior_education_guard.sql (TX.12). Run by SqlScriptTest on a fresh,
-- fully migrated database.
--
-- Art. 21: U1 sums ECTS and U2 takes the per-cycle просек from these rows. Once an
-- application leaves DRAFT they are the basis of a decision, so they are frozen.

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
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
VALUES (1, 'INF', 'Информатика', 'Informatics', 3, 180);
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date,
                  enrollment_deadline, selection_criteria)
VALUES (1, '2098/2099', 'Конкурс', 'Call', 'PUBLISHED', DATE '2098-03-01', DATE '2098-10-01',
        TIMESTAMPTZ '2098-04-30 23:59+02', TIMESTAMPTZ '2098-05-15 12:00+02',
        TIMESTAMPTZ '2098-05-25 23:59+02', TIMESTAMPTZ '2098-06-10 12:00+02',
        TIMESTAMPTZ '2098-09-15 23:59+02', 'Просек и релевантност на истражувачкиот интерес.');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (1, 1, 1, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
VALUES (1, 'Ана', 'С', 'ana@e.mk', DATE '1998-04-12', 'MK', 'NATIONAL_ID', '1'),
       (2, 'Боб', 'П', 'bob@e.mk', DATE '1997-01-05', 'MK', 'NATIONAL_ID', '2');
-- 1 = DRAFT, 2 = SUBMITTED. Inserted directly; V2's guard governs UPDATEs only.
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
VALUES (1, 1, 1, NULL, 'DRAFT', NULL),
       (2, 2, 1, 'INF-2098-0002', 'SUBMITTED', TIMESTAMPTZ '2098-04-20 10:00+02');
INSERT INTO prior_education (id, application_id, kind, institution, program_name, ects, gpa, completed_on)
VALUES (1, 1, 'FIRST_CYCLE',  'ФИНКИ', 'Информатика', 180, 8.50, DATE '2020-06-01'),
       (2, 1, 'SECOND_CYCLE', 'ФИНКИ', 'Информатика', 120, 8.80, DATE '2022-06-01'),
       (3, 2, 'FIRST_CYCLE',  'ФИНКИ', 'Информатика', 180, 7.90, DATE '2020-06-01');

\echo ''
\echo '=================== a DRAFT is still the candidate''s to edit ==================='
SELECT expect_accept('edit a prior study of a DRAFT application (prior_education_guard_tg)',
  $$UPDATE prior_education SET gpa = 8.60 WHERE id = 1$$);
SELECT expect_accept('delete a prior study of a DRAFT application (prior_education_guard_tg)',
  $$DELETE FROM prior_education WHERE id = 2$$);

\echo ''
\echo '=================== after submission the rows are the basis of a decision ==================='
SELECT expect_reject('edit the просек of a SUBMITTED application rejected (prior_education_guard_tg)',
  $$UPDATE prior_education SET gpa = 9.50 WHERE id = 3$$);
SELECT expect_reject('delete a prior study of a SUBMITTED application rejected (prior_education_guard_tg)',
  $$DELETE FROM prior_education WHERE id = 3$$);
SELECT expect_reject('move a DRAFT''s prior study onto a SUBMITTED application rejected (prior_education_guard_tg)',
  $$UPDATE prior_education SET application_id = 2, kind = 'SECOND_CYCLE' WHERE id = 1$$);
SELECT expect_reject('move a SUBMITTED application''s prior study onto a DRAFT rejected (prior_education_guard_tg)',
  $$UPDATE prior_education SET application_id = 1, kind = 'INTEGRATED' WHERE id = 3$$);
SELECT CASE WHEN (SELECT gpa FROM prior_education WHERE id = 3) = 7.90
            THEN 'PASS   the refused edit left the просек as submitted'
            ELSE 'FAIL   the refused edit changed the просек' END;

\echo ''
\echo '=================== what stays possible ==================='
SELECT expect_accept('an explicit admin override may correct a submitted prior study (V7 convention)',
  $q$DO $do$ BEGIN
      PERFORM set_config('app.admin_override', 'true', true);
      UPDATE prior_education SET institution = 'ФИНКИ, УКИМ' WHERE id = 3;
    END $do$ $q$);
SELECT expect_accept('deleting a submitted application still cascades to its prior studies',
  $q$DO $do$ BEGIN
      DELETE FROM application WHERE id = 2;
      IF EXISTS (SELECT 1 FROM prior_education WHERE application_id = 2) THEN
          RAISE EXCEPTION 'prior studies survived the cascade';
      END IF;
    END $do$ $q$);
