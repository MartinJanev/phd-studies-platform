-- Constraint tests for V3__mentors_and_capacity.sql. Fresh DB, V1+V2+V3 applied.
--   psql -f V1 ; psql -f V2 ; psql -f V3 ; psql -f V3_capacity_tests.sql
--
-- Applications are seeded directly at RANKED (INSERT bypasses the V2 status guard,
-- which governs UPDATEs), then the single RANKED -> PRELIMINARY_ACCEPTED move exercises
-- both the V2 edge guard and the V3 capacity guard.

CREATE OR REPLACE FUNCTION expect_reject(p_label text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
    BEGIN EXECUTE p_sql; EXCEPTION WHEN others THEN RETURN 'PASS   ' || p_label; END;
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
-- programme total capacity = 2
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline, selection_criteria)
VALUES (1, '2026/2027', 'Конкурс', 'Call', 'PUBLISHED', DATE '2026-03-01', DATE '2026-10-01',
        TIMESTAMPTZ '2026-04-30 23:59+02', TIMESTAMPTZ '2026-05-15 12:00+02', TIMESTAMPTZ '2026-05-25 23:59+02',
        TIMESTAMPTZ '2026-06-10 12:00+02', TIMESTAMPTZ '2026-09-15 23:59+02', 'Просек и релевантност на истражувачкиот интерес.');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (1, 1, 1, 2, 60000, 300, 360, 8.00, 'B2');

-- mentors: A accredited with 1 slot, B with 2 slots; C exists but is NOT accredited here.
INSERT INTO mentor (id, first_name, last_name, email) VALUES
  (1, 'Билјана', 'Тојтовска', 'biljana@finki.ukim.mk'),
  (2, 'Слободан', 'Калајџиски', 'slobodan@finki.ukim.mk'),
  (3, 'Ненад',   'Никадворец', 'nenad@finki.ukim.mk');
SELECT setval(pg_get_serial_sequence('mentor','id'), 3);
INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES
  (1, 1, 1),   -- mentor A: 1 slot
  (1, 2, 2);   -- mentor B: 2 slots

-- six candidates
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
SELECT g, 'Cand'||g, 'Test', 'c'||g||'@example.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '99'||g
FROM generate_series(1,6) g;
SELECT setval(pg_get_serial_sequence('candidate','id'), 6);

-- six applications seeded at RANKED, each proposing a mentor (or none).
--  app1 -> mentor A     app2 -> mentor A     app3 -> mentor B     app4 -> mentor B
--  app5 -> no mentor    app6 -> mentor B but NO initial consent (for the Art 31 gate)
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id) VALUES
  (1, 1, 1, 'INF-0001', 'RANKED', TIMESTAMPTZ '2026-04-20 10:00+02', 1),
  (2, 2, 1, 'INF-0002', 'RANKED', TIMESTAMPTZ '2026-04-20 10:00+02', 1),
  (3, 3, 1, 'INF-0003', 'RANKED', TIMESTAMPTZ '2026-04-20 10:00+02', 2),
  (4, 4, 1, 'INF-0004', 'RANKED', TIMESTAMPTZ '2026-04-20 10:00+02', 2),
  (5, 5, 1, 'INF-0005', 'RANKED', TIMESTAMPTZ '2026-04-20 10:00+02', NULL),
  (6, 6, 1, 'INF-0006', 'RANKED', TIMESTAMPTZ '2026-04-20 10:00+02', 2);
SELECT setval(pg_get_serial_sequence('application','id'), 6);

-- initial consent for the mentors each app proposes (Art. 31)
INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES
  (1, 1, 'INITIAL', TRUE),
  (2, 1, 'INITIAL', TRUE),
  (3, 2, 'INITIAL', TRUE),
  (4, 2, 'INITIAL', TRUE);

SET app.actor_role = 'SP_COUNCIL';
SET app.actor_user = 'sovet.k';

\echo ''
\echo '=================== acceptance preconditions ==================='
SELECT expect_reject('accept with NO proposed mentor rejected (Art 20(3))',
  $$UPDATE application SET status='PRELIMINARY_ACCEPTED' WHERE id=5$$);

-- app with a mentor not accredited here: point app5 at mentor C (id 3)
UPDATE application SET proposed_mentor_id=3 WHERE id=5;
SELECT expect_reject('accept with a mentor not on the accredited list rejected',
  $$UPDATE application SET status='PRELIMINARY_ACCEPTED' WHERE id=5$$);

\echo ''
\echo '=================== Art 31 initial consent gate ==================='
-- app6 proposes mentor B but has NO initial consent. Nothing is accepted yet, so
-- capacity is free — the only reason to reject is the missing consent. app6 stays
-- RANKED afterwards, leaving the capacity arithmetic below untouched.
SELECT expect_reject('accept without the mentor''s INITIAL consent rejected (Art 31)',
  $$UPDATE application SET status='PRELIMINARY_ACCEPTED' WHERE id=6$$);

\echo ''
\echo '=================== mentor capacity (Art 20(3)) ==================='
-- mentor A has 1 slot. Accept app1 (mentor A) -> ok.
SELECT expect_accept('accept app1 onto mentor A (1/1) succeeds',
  $$UPDATE application SET status='PRELIMINARY_ACCEPTED' WHERE id=1$$);
-- app2 also proposes mentor A -> would be 2nd on a 1-slot mentor -> rejected.
SELECT expect_reject('accept app2 onto mentor A (2/1) rejected — mentor full',
  $$UPDATE application SET status='PRELIMINARY_ACCEPTED' WHERE id=2$$);

\echo ''
\echo '=================== programme capacity (Art 20(5)) ==================='
-- programme has 2 slots. app1 already took one. Accept app3 (mentor B) -> 2/2 ok.
SELECT expect_accept('accept app3 onto mentor B (programme 2/2) succeeds',
  $$UPDATE application SET status='PRELIMINARY_ACCEPTED' WHERE id=3$$);
-- app4 (mentor B, who still has a free slot) would make programme 3/2 -> rejected by csp cap.
SELECT expect_reject('accept app4: mentor B has room but programme is full (3/2) rejected',
  $$UPDATE application SET status='PRELIMINARY_ACCEPTED' WHERE id=4$$);

\echo ''
\echo '=================== withdrawing frees a slot ==================='
SET app.actor_role='CANDIDATE'; SET app.actor_user='c1';
UPDATE application SET status='WITHDRAWN' WHERE id=1;   -- frees mentor A + one programme slot
SET app.actor_role='SP_COUNCIL'; SET app.actor_user='sovet.k';
SELECT expect_accept('after a withdrawal, app4 can now be accepted (2/2 again)',
  $$UPDATE application SET status='PRELIMINARY_ACCEPTED' WHERE id=4$$);

\echo ''
\echo '=================== Art 31 final consent gate at enrollment ==================='
-- advance app3 to FINAL_ACCEPTED (Board), then try to enrol without final consent.
SET app.actor_role='DOCTORAL_BOARD'; SET app.actor_user='board';
UPDATE application SET status='FINAL_ACCEPTED' WHERE id=3;
SET app.actor_role='CANDIDATE'; SET app.actor_user='c3';
SELECT expect_reject('enrol without FINAL consent rejected (Art 31)',
  $$UPDATE application SET status='ENROLLED' WHERE id=3$$);
INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (3, 2, 'FINAL', TRUE);
SELECT expect_accept('enrol with FINAL consent succeeds',
  $$UPDATE application SET status='ENROLLED' WHERE id=3$$);

\echo ''
\echo '=================== structural constraints ==================='
SELECT expect_reject('mentor slots = 0 rejected',
  $$INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1,3,0)$$);
SELECT expect_reject('duplicate consent stage per application rejected',
  $$INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (3,2,'FINAL',TRUE)$$);
SELECT expect_reject('unknown consent stage rejected',
  $$INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (4,2,'MAYBE',TRUE)$$);

\echo ''
\echo '=================== final occupancy snapshot ==================='
SELECT proposed_mentor_id AS mentor, count(*) AS occupying
FROM application
WHERE call_study_program_id=1 AND status IN ('PRELIMINARY_ACCEPTED','FINAL_ACCEPTED','ENROLLED')
GROUP BY proposed_mentor_id ORDER BY 1;
