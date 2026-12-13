-- H.3b: the constraints and triggers of V24__subject_enrolment_and_signature.sql that no test named
-- yet, each named by the check that proves it fires. Run by SqlScriptTest on a fresh, fully
-- migrated database.
--
-- The subjects a candidate on the конечна листа chooses with the mentor. A signed choice is
-- frozen: it is changed or removed only after the signature is withdrawn. The selection rules
-- themselves are proven in V41_subject_rules_tests.sql.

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
INSERT INTO course (id, code, name, ects, catalogue, mandatory, semester_min, semester_max) VALUES
  (9901, 'H3B-K1', 'Напреден 1', 6, 'KNI', FALSE, 1, 2),
  (9902, 'H3B-K2', 'Напреден 2', 6, 'KNI', FALSE, 1, 2);
-- A pick already signed by the mentor, inserted as such: the signing rules are V41's to prove.
INSERT INTO student_course_enrolment (id, application_id, course_id, semester, academic_year,
                                      selected_by, signed_by, signed_at)
VALUES (901, 901, 9901, 1, '2098/2099', 'c901', 'mentor', now());

\echo ''
\echo '=================== student_course_enrolment ==================='
SELECT expect_rejected_by('a pick is for a candidature that exists',
  'sce_application_fk',
  $$INSERT INTO student_course_enrolment (application_id, course_id, semester, academic_year, selected_by)
    VALUES (999999, 9902, 1, '2098/2099', 'c901')$$);
SELECT expect_rejected_by('of a course that exists',
  'sce_course_fk',
  $$INSERT INTO student_course_enrolment (application_id, course_id, semester, academic_year, selected_by)
    VALUES (901, 999999, 1, '2098/2099', 'c901')$$);
SELECT expect_rejected_by('by a candidate on the конечна листа',
  'sce_require_final_accepted_trg',
  $$INSERT INTO student_course_enrolment (application_id, course_id, semester, academic_year, selected_by)
    VALUES (902, 9902, 1, '2098/2099', 'c902')$$);
SELECT expect_rejected_by('a signed pick is not swapped for another course',
  'sce_signed_is_frozen_trg',
  $$UPDATE student_course_enrolment SET course_id = 9902 WHERE id = 901$$);
SELECT expect_rejected_by('nor moved to another semester',
  'sce_signed_is_frozen_trg',
  $$UPDATE student_course_enrolment SET semester = 2 WHERE id = 901$$);
SELECT expect_rejected_by('nor removed',
  'sce_signed_not_deletable_trg',
  $$DELETE FROM student_course_enrolment WHERE id = 901$$);
