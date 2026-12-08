-- Constraint tests for V7__lists.sql. Fresh DB, V1..V7 applied.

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
  (1,'INF','Информатика','Informatics',3,180),(2,'KNI','КНИ','CS',3,180);
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline, selection_criteria)
VALUES (1,'2026/2027','Конкурс','Call','PUBLISHED', DATE '2026-03-01', DATE '2026-10-01',
        TIMESTAMPTZ '2026-04-30 23:59+02', TIMESTAMPTZ '2026-05-15 12:00+02', TIMESTAMPTZ '2026-05-25 23:59+02',
        TIMESTAMPTZ '2026-06-10 12:00+02', TIMESTAMPTZ '2026-09-15 23:59+02', 'Просек и релевантност на истражувачкиот интерес.');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min) VALUES
  (1,1,1,10,60000,300,360,8.00,'B2'),
  (2,1,2,10,60000,300,360,8.00,'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship, identity_document_type, identity_document_number)
SELECT g,'C'||g,'T','c'||g||'@e.mk',DATE '1997-01-01','MK','NATIONAL_ID','9'||g FROM generate_series(1,3) g;
SELECT setval(pg_get_serial_sequence('candidate','id'),3);
-- apps 1,2 on INF (csp1); app3 on KNI (csp2). Seeded at RANKED (a non-occupying state,
-- so the V3 capacity trigger does not fire on these direct inserts). List membership is
-- independent of status here.
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at) VALUES
  (1,1,1,'INF-0001','RANKED', TIMESTAMPTZ '2026-04-20 10:00+02'),
  (2,2,1,'INF-0002','RANKED', TIMESTAMPTZ '2026-04-20 10:00+02'),
  (3,3,2,'KNI-0001','RANKED', TIMESTAMPTZ '2026-04-20 10:00+02');
SELECT setval(pg_get_serial_sequence('application','id'),3);
-- Art. 26(1), V40: the листи come after the конкурс has closed.
UPDATE call SET status = 'ACTIVE' WHERE id = 1;
UPDATE call SET status = 'CLOSED' WHERE id = 1;

\echo ''
\echo '=================== list structure ==================='
INSERT INTO admission_list (id, call_study_program_id, list_type) VALUES (1,1,'PRELIMINARY_ADMITTED');
SELECT setval(pg_get_serial_sequence('admission_list','id'),1);
SELECT expect_reject('unknown list_type rejected',
  $$INSERT INTO admission_list (call_study_program_id, list_type) VALUES (1,'WAITLIST')$$);
SELECT expect_reject('two lists of the same type for one programme rejected',
  $$INSERT INTO admission_list (call_study_program_id, list_type) VALUES (1,'PRELIMINARY_ADMITTED')$$);
SELECT expect_reject('published=true without publication metadata rejected',
  $$INSERT INTO admission_list (call_study_program_id, list_type, published) VALUES (1,'FINAL',TRUE)$$);

\echo ''
\echo '=================== entries and cross-programme integrity ==================='
SELECT expect_accept('add INF applications to the INF list',
  $$INSERT INTO admission_list_entry (admission_list_id, application_id, rank) VALUES (1,1,1),(1,2,2)$$);
SELECT expect_reject('add a KNI application to the INF list rejected (wrong programme)',
  $$INSERT INTO admission_list_entry (admission_list_id, application_id, rank) VALUES (1,3,3)$$);
SELECT expect_reject('duplicate application on the same list rejected',
  $$INSERT INTO admission_list_entry (admission_list_id, application_id) VALUES (1,1)$$);
SELECT expect_reject('rank 0 rejected',
  $$INSERT INTO admission_list_entry (admission_list_id, application_id, rank) VALUES (1,3,0)$$);

\echo ''
\echo '=================== anonymisation: the published view shows the code, not the name ==================='
UPDATE admission_list SET published=TRUE, published_at=now(), published_by='coordinator' WHERE id=1;
-- the view exposes application_code + rank; it has no candidate-name column at all
SELECT expect_accept('published view is queryable and exposes the шифра/код',
  $$SELECT application_code, rank FROM published_admission_list WHERE list_id=1$$);
-- Asked of the catalog rather than by selecting the column and expecting an error: an
-- "undefined column" is SQLSTATE 42703, which expect_reject treats as broken test SQL.
-- Checks every identifying column, not only first_name (Art. 26(3): шифра only).
SELECT CASE WHEN NOT EXISTS (
         SELECT 1 FROM information_schema.columns
          WHERE table_name = 'published_admission_list'
            AND column_name IN ('first_name', 'last_name', 'email', 'date_of_birth',
                                'identity_document_number', 'candidate_id'))
       THEN 'PASS   the published view exposes no identifying column (anonymisation)'
       ELSE 'FAIL   the published view exposes an identifying column (anonymisation)' END;

\echo ''
\echo '=================== final-list immutability (Art 29(3)) ==================='
-- list 1 is now published
SELECT expect_reject('modifying a published list rejected',
  $$UPDATE admission_list SET published_by='someone-else' WHERE id=1$$);
SELECT expect_reject('adding an entry to a published list rejected',
  $$INSERT INTO admission_list_entry (admission_list_id, application_id) VALUES (1,3)$$);
SELECT expect_reject('changing an entry of a published list rejected',
  $$UPDATE admission_list_entry SET rank=9 WHERE admission_list_id=1 AND application_id=1$$);
SELECT expect_reject('deleting a published list rejected',
  $$DELETE FROM admission_list WHERE id=1$$);

\echo ''
\echo '=================== the audited administrative override ==================='
SET app.admin_override = 'true';
SELECT expect_accept('with the administrative override, a published entry can be corrected',
  $$UPDATE admission_list_entry SET rank=1 WHERE admission_list_id=1 AND application_id=1$$);
RESET app.admin_override;
SELECT expect_reject('once the override is cleared, the list is frozen again',
  $$UPDATE admission_list_entry SET rank=5 WHERE admission_list_id=1 AND application_id=1$$);

\echo ''
\echo '=================== published list content ==================='
SELECT list_type, application_code, rank FROM published_admission_list WHERE list_id=1;
