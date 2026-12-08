-- Constraint tests for V2__status_machine_audit_and_guard.sql
--
-- Run against a FRESH database with V1 and V2 both applied:
--   psql -f src/main/resources/db/migration/V1__initial_schema.sql
--   psql -f src/main/resources/db/migration/V2__status_machine_audit_and_guard.sql
--   psql -f src/test/resources/db/V2_transition_tests.sql
--
-- Uses SET (session-level) for the app.actor_* settings, so a single psql session
-- carries them; each test resets what it needs. Interim form — ports to JUnit later.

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
  (1, 'INF', 'Информатика', 'Informatics', 3, 180);
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline, selection_criteria)
VALUES (1, '2026/2027', 'Конкурс', 'Call', 'PUBLISHED', DATE '2026-03-01', DATE '2026-10-01',
        TIMESTAMPTZ '2026-04-30 23:59+02', TIMESTAMPTZ '2026-05-15 12:00+02', TIMESTAMPTZ '2026-05-25 23:59+02',
        TIMESTAMPTZ '2026-06-10 12:00+02', TIMESTAMPTZ '2026-09-15 23:59+02', 'Просек и релевантност на истражувачкиот интерес.');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (1, 1, 1, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
VALUES (1, 'Ана', 'Стојанова', 'ana@example.mk', DATE '1998-04-12', 'MK', 'NATIONAL_ID', '1204998455012');
-- An application already SUBMITTED (inserted directly — the guard only governs UPDATEs).
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
VALUES (1, 1, 1, 'INF-2026-0001', 'SUBMITTED', TIMESTAMPTZ '2026-04-20 10:00+02');
SELECT setval(pg_get_serial_sequence('application','id'), 1);

\echo ''
\echo '=================== the guard needs an actor (invariant 6) ==================='
-- No app.actor_* set at all.
SELECT expect_reject('transition with NO actor set is rejected',
  $$UPDATE application SET status='UNDER_ADMINISTRATIVE_REVIEW' WHERE id=1$$);

\echo ''
\echo '=================== legal edge with the right role passes ==================='
SET app.actor_role = 'ADMIN_OFFICE';
SET app.actor_user = 'sluzba.filip';
SELECT expect_accept('SUBMITTED -> UNDER_ADMINISTRATIVE_REVIEW by ADMIN_OFFICE',
  $$UPDATE application SET status='UNDER_ADMINISTRATIVE_REVIEW' WHERE id=1$$);
-- ... and it wrote exactly one audit row, with the actor.
SELECT CASE WHEN count(*)=1 AND bool_and(actor_user='sluzba.filip' AND actor_role='ADMIN_OFFICE')
            THEN 'PASS   audit row written with actor'
            ELSE 'FAIL   audit row missing or wrong' END
FROM application_status_change WHERE application_id=1;

\echo ''
\echo '=================== wrong role for a legal edge is rejected ==================='
-- CANDIDATE cannot do the administrative -> academic hand-off.
SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'ana';
SELECT expect_reject('UNDER_ADMINISTRATIVE_REVIEW -> UNDER_ACADEMIC_REVIEW by CANDIDATE rejected',
  $$UPDATE application SET status='UNDER_ACADEMIC_REVIEW' WHERE id=1$$);

\echo ''
\echo '=================== illegal jump is rejected ==================='
SET app.actor_role = 'ADMIN_OFFICE';
SET app.actor_user = 'sluzba.filip';
SELECT expect_reject('UNDER_ADMINISTRATIVE_REVIEW -> ENROLLED (no such edge) rejected',
  $$UPDATE application SET status='ENROLLED' WHERE id=1$$);
-- legal next step for this role:
SELECT expect_accept('UNDER_ADMINISTRATIVE_REVIEW -> UNDER_ACADEMIC_REVIEW by ADMIN_OFFICE',
  $$UPDATE application SET status='UNDER_ACADEMIC_REVIEW' WHERE id=1$$);

\echo ''
\echo '=================== reason required for INELIGIBLE (invariant 5) ==================='
SET app.actor_role = 'SP_COUNCIL';
SET app.actor_user = 'sovet.k';
RESET app.transition_reason;
SELECT expect_reject('-> INELIGIBLE with NO reason code rejected',
  $$UPDATE application SET status='INELIGIBLE' WHERE id=1$$);
SET app.transition_reason = 'BOGUS_CODE';
SELECT expect_reject('-> INELIGIBLE with an UNKNOWN reason code rejected (FK)',
  $$UPDATE application SET status='INELIGIBLE' WHERE id=1$$);
SET app.transition_reason = 'INSUFFICIENT_GPA';
SELECT expect_accept('-> INELIGIBLE with a valid reason code accepted',
  $$UPDATE application SET status='INELIGIBLE' WHERE id=1$$);
-- the reason landed in the audit row
SELECT CASE WHEN reason_code='INSUFFICIENT_GPA' THEN 'PASS   reason recorded on audit row'
            ELSE 'FAIL   reason not recorded' END
FROM application_status_change WHERE application_id=1 AND to_status='INELIGIBLE';

\echo ''
\echo '=================== D1: an INELIGIBLE candidate may appeal ==================='
RESET app.transition_reason;
SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'ana';
SELECT expect_accept('INELIGIBLE -> APPEAL_SUBMITTED by CANDIDATE (D1)',
  $$UPDATE application SET status='APPEAL_SUBMITTED' WHERE id=1$$);

\echo ''
\echo '=================== terminal state has no way out ==================='
-- drive a second application to WITHDRAWN, then try to leave it. Needs its own
-- candidate — V1's UNIQUE(candidate, csp) forbids two applications to the same pair.
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
VALUES (2, 'Bojan', 'Petrov', 'bojan@example.mk', DATE '1997-03-03', 'MK', 'NATIONAL_ID', '0303997455013');
SELECT setval(pg_get_serial_sequence('candidate','id'), 2);
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
VALUES (2, 2, 1, 'INF-2026-0002', 'SUBMITTED', TIMESTAMPTZ '2026-04-20 10:00+02');
SELECT setval(pg_get_serial_sequence('application','id'), 2);
SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'ana';
UPDATE application SET status='WITHDRAWN' WHERE id=2;
SELECT expect_reject('WITHDRAWN -> anything is rejected (terminal, no outgoing edge)',
  $$UPDATE application SET status='SUBMITTED' WHERE id=2$$);

\echo ''
\echo '=================== status must exist (FK replaced V1 CHECK) ==================='
SET app.actor_role = 'ADMIN_OFFICE';
SET app.actor_user = 'x';
SELECT expect_reject('unknown status value rejected (application_status_fk)',
  $$UPDATE application SET status='ACCEPTED' WHERE id=1$$);

\echo ''
\echo '=================== full audit trail exists for application 1 ==================='
SELECT string_agg(from_status || '->' || to_status, ', ' ORDER BY changed_at) AS trail
FROM application_status_change WHERE application_id=1;
