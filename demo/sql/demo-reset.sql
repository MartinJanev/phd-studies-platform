-- demo-reset.sql — put the demo database into a known good state.
--
--   docker exec -i phd-db psql -U phd -d phd < demo/sql/demo-reset.sql
--
-- Safe to run as often as you like, including mid-demo if something goes sideways. It
-- clears every candidature and list but keeps the accounts, the конкурс, the study
-- programmes and the accredited mentors that DevDataSeeder created — so the app does not
-- need restarting and you can just refresh the browser.
--
-- WHAT IT STAGES, and why each one is there:
--
--   Ана        ИНФ  DRAFT                  — the candidate portal, with nothing filled in
--   Бојан      ИНФ  SUBMITTED, 2 documents — the administrative gate, with real PDFs to open
--   Вера       ИНФ  UNDER_ACADEMIC_REVIEW  — 7.90 + 9.10: the Art. 21 «посебно» case
--   Горан      КНИ  UNDER_ACADEMIC_REVIEW  — the SAME numbers on a programme with no exception
--   Марија     ИНФ  ELIGIBLE               — ready to rank
--   Никола     ИНФ  ELIGIBLE               — ready to rank
--
-- ИНФ is set to TWO places against three eligible candidates, so the line Art. 20(5) draws
-- through the совет's ranking is visible rather than theoretical. Вера being mid-review is
-- also deliberate: V21 refuses to form the lists until she is decided.
--
-- Passwords are all `lozinka` — the hash is copied from the account DevDataSeeder made.

BEGIN;

-- ---------------------------------------------------------------------------
-- Clear the candidature layer. Published lists are immutable (V7), so the
-- documented override is needed to remove them; that is exactly what it is for.
-- ---------------------------------------------------------------------------
SET LOCAL app.admin_override = 'true';

-- An ENROLLED student's Art. 32(2) signatures are frozen (V18), so they cannot simply be
-- deleted — and rightly not. Rather than switching the guard off, wind the application back
-- through the audited path the app itself uses: V2 reads the actor from these settings and
-- writes the audit row, and V10 lets SYSTEM_ADMIN make the move. Every guard stays armed.
SET LOCAL app.actor_role = 'SYSTEM_ADMIN';
SET LOCAL app.actor_user = 'demo-reset';
SET LOCAL app.transition_note = 'demo reset';
-- The досие goes first: an application cannot leave ENROLLED while it has one (V34).
DELETE FROM doctoral_student_status_change;
DELETE FROM doctoral_student_deadline_extension;
DELETE FROM doctoral_student_hold;
DELETE FROM doctoral_student;
UPDATE application SET status = 'FINAL_ACCEPTED' WHERE status = 'ENROLLED';

DELETE FROM admission_list_entry;
DELETE FROM admission_list;
DELETE FROM study_contract_signature;
DELETE FROM study_contract;
DELETE FROM appeal_document;
DELETE FROM appeal;
DELETE FROM application_condition_result;
DELETE FROM application_status_change;
DELETE FROM application_document;
DELETE FROM prior_education;
DELETE FROM mentor_consent;
DELETE FROM application;

-- Keep only the accounts DevDataSeeder created; the demo candidates are rebuilt below.
DELETE FROM app_user WHERE email IN
    ('bojan@example.mk', 'vera@example.mk', 'goran@example.mk', 'marija@example.mk', 'nikola@example.mk');
DELETE FROM candidate WHERE email IN
    ('bojan@example.mk', 'vera@example.mk', 'goran@example.mk', 'marija@example.mk', 'nikola@example.mk');

-- Step 05 closes the конкурс before forming the листи (Art. 26(1), V40), and V15 lets a
-- конкурс's lifecycle move only forwards, on purpose. A reset is the one place that needs it
-- backwards, so it lifts that one trigger for this one statement, inside this transaction,
-- and only for the демо конкурс, which DevDataSeeder created PUBLISHED. Before the inserts
-- below: a closed конкурс accepts no submission (V27).
ALTER TABLE call DISABLE TRIGGER call_lifecycle_tg;
UPDATE call SET status = 'PUBLISHED' WHERE status IN ('ACTIVE', 'CLOSED');
ALTER TABLE call ENABLE TRIGGER call_lifecycle_tg;

-- Two places, three eligible candidates: the capacity line becomes visible.
UPDATE call_study_program SET available_slots = 2 WHERE id = 1;   -- ИНФ 2026/2027

-- ---------------------------------------------------------------------------
-- The candidates
-- ---------------------------------------------------------------------------
INSERT INTO candidate (first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
VALUES ('Бојан','Петров','bojan@example.mk',  DATE '1997-01-10','MK','NATIONAL_ID','1001997455013'),
       ('Вера','Илиева','vera@example.mk',    DATE '1996-02-11','MK','NATIONAL_ID','1102996455014'),
       ('Горан','Наумов','goran@example.mk',  DATE '1995-03-12','MK','NATIONAL_ID','1203995455015'),
       ('Марија','Ристова','marija@example.mk',DATE '1997-05-14','MK','NATIONAL_ID','1405997455016'),
       ('Никола','Јованов','nikola@example.mk',DATE '1996-06-15','MK','NATIONAL_ID','1506996455017');

INSERT INTO app_user (username, password_hash, full_name, email, role, candidate_id, active)
SELECT v.username,
       (SELECT password_hash FROM app_user WHERE username = 'ana'),
       c.first_name || ' ' || c.last_name, c.email, 'CANDIDATE', c.id, TRUE
  FROM candidate c
  JOIN (VALUES ('bojan@example.mk','bojan'), ('vera@example.mk','vera'),
               ('goran@example.mk','goran'), ('marija@example.mk','marija'),
               ('nikola@example.mk','nikola')) AS v(email, username) ON v.email = c.email;

-- The dean signs the договор (Art. 32(2), V42). A database seeded before V42 has no such
-- account, so make sure it exists; on a fresh one DevDataSeeder already created it.
INSERT INTO app_user (username, password_hash, full_name, email, role, active)
SELECT 'dekan', (SELECT password_hash FROM app_user WHERE username = 'ana'),
       'Декан', 'dekan@finki.ukim.mk', 'DEAN', TRUE
 WHERE NOT EXISTS (SELECT 1 FROM app_user WHERE username = 'dekan');

-- ---------------------------------------------------------------------------
-- The candidatures, staged at the point each screen needs
-- ---------------------------------------------------------------------------
-- Everything starts as a DRAFT, because that is the only way in: Art. 25's guard refuses a
-- submission whose mandatory documents are missing, and those documents cannot exist before
-- the application row does. Documents and prior education go on next, and only then is each
-- candidature moved to where the demo needs it — through the same audited transition the app
-- uses, so every guard stays armed and the audit trail is real.
INSERT INTO application (candidate_id, call_study_program_id, status, proposed_mentor_id)
SELECT c.id, 1, 'DRAFT', 1 FROM candidate c
 WHERE c.email IN ('ana@example.mk','bojan@example.mk','vera@example.mk',
                   'marija@example.mk','nikola@example.mk')
UNION ALL
SELECT c.id, 2, 'DRAFT', 1 FROM candidate c WHERE c.email = 'goran@example.mk';

-- Art. 31 initial consent, so nobody is blocked by V3 later.
INSERT INTO mentor_consent (application_id, mentor_id, stage, granted)
SELECT a.id, 1, 'INITIAL', TRUE FROM application a;

-- ---------------------------------------------------------------------------
-- Prior education — the numbers ARE the demo
-- ---------------------------------------------------------------------------
-- Вера and Горан carry IDENTICAL studies: 7.90 in the first cycle, 9.10 in the second.
-- Their average is 8.50 and would pass a naive check; Art. 21 takes 7.90 and does not.
-- ИНФ grants the Art. 21 exception at 7.50 and КНИ does not, so the same person is eligible
-- on one programme and not on the other — and neither number appears in the code.
INSERT INTO prior_education (application_id, kind, institution, program_name, ects, gpa, taught_in_english, completed_on)
SELECT a.id, 'FIRST_CYCLE',  'ФИНКИ, УКИМ', 'Софтверско инженерство', 180, v.gpa1, FALSE, DATE '2019-07-01'
  FROM application a JOIN candidate c ON c.id = a.candidate_id
  JOIN (VALUES ('vera@example.mk', 7.90, 9.10), ('goran@example.mk', 7.90, 9.10),
               ('marija@example.mk', 9.50, 9.20), ('nikola@example.mk', 8.20, 8.10),
               ('bojan@example.mk', 8.80, 8.60)) AS v(email, gpa1, gpa2) ON v.email = c.email
UNION ALL
SELECT a.id, 'SECOND_CYCLE', 'ФИНКИ, УКИМ', 'Интелигентни системи',   120, v.gpa2, TRUE,  DATE '2021-09-01'
  FROM application a JOIN candidate c ON c.id = a.candidate_id
  JOIN (VALUES ('vera@example.mk', 7.90, 9.10), ('goran@example.mk', 7.90, 9.10),
               ('marija@example.mk', 9.50, 9.20), ('nikola@example.mk', 8.20, 8.10),
               ('bojan@example.mk', 8.80, 8.60)) AS v(email, gpa1, gpa2) ON v.email = c.email;

-- ---------------------------------------------------------------------------
-- Documents (Art. 25). Every candidature past DRAFT needs the mandatory ones, and the
-- storage_ref points at a PDF already in uploads/ so the administrative gate has a real
-- file to open.
-- ---------------------------------------------------------------------------
INSERT INTO application_document (application_id, document_type_code, file_name, content_type,
                                  size_bytes, storage_ref, uploaded_at)
SELECT a.id, d.code, d.label || '-' || v.slug || '.pdf',
       'application/pdf', 182000, '2b7e5e0b-8823-4696-bbee-45064a41f658.pdf', now()
  FROM application a
  JOIN candidate c ON c.id = a.candidate_id
  JOIN (VALUES ('bojan@example.mk','petrov'), ('vera@example.mk','ilieva'),
               ('goran@example.mk','naumov'), ('marija@example.mk','ristova'),
               ('nikola@example.mk','jovanov')) AS v(email, slug) ON v.email = c.email
  CROSS JOIN (VALUES ('APPLICATION_FORM','prijava'), ('CV','cv')) AS d(code, label);
       -- Ана is absent on purpose: she stays a draft with nothing uploaded yet.

-- ---------------------------------------------------------------------------
-- Move each candidature to where the demo needs it. SYSTEM_ADMIN may make any move
-- (V10) and V2 writes the audit row naming it, so nothing is smuggled past a guard.
-- ---------------------------------------------------------------------------
UPDATE application a SET status = 'SUBMITTED',
       application_code = 'INF-2026-BOJAN1', submitted_at = now()
  FROM candidate c WHERE c.id = a.candidate_id AND c.email = 'bojan@example.mk';

UPDATE application a SET status = 'UNDER_ACADEMIC_REVIEW',
       application_code = 'INF-2026-VERA01', submitted_at = now()
  FROM candidate c WHERE c.id = a.candidate_id AND c.email = 'vera@example.mk';

UPDATE application a SET status = 'UNDER_ACADEMIC_REVIEW',
       application_code = 'KNI-2026-GORAN1', submitted_at = now()
  FROM candidate c WHERE c.id = a.candidate_id AND c.email = 'goran@example.mk';

-- Марија and Никола are staged as DECIDED, not merely as ELIGIBLE: since V38 a status of
-- ELIGIBLE needs the совет's recorded decision behind it, and the decision is written at the
-- gate. So: to the gate, the five conditions, then the decision with the move away from it.
UPDATE application a SET status = 'UNDER_ACADEMIC_REVIEW',
       application_code = 'INF-2026-MARIJA', submitted_at = now()
  FROM candidate c WHERE c.id = a.candidate_id AND c.email = 'marija@example.mk';

UPDATE application a SET status = 'UNDER_ACADEMIC_REVIEW',
       application_code = 'INF-2026-NIKOLA', submitted_at = now()
  FROM candidate c WHERE c.id = a.candidate_id AND c.email = 'nikola@example.mk';

INSERT INTO application_condition_result (application_id, condition_code, outcome, evaluated_by, evaluated_at)
SELECT a.id, u.code, 'MET', 'demo-reset', now()
  FROM application a
  JOIN candidate c ON c.id = a.candidate_id
 CROSS JOIN (VALUES ('U1'), ('U2'), ('U3'), ('U4'), ('U5')) AS u(code)
 WHERE c.email IN ('marija@example.mk', 'nikola@example.mk');

UPDATE application a SET status = 'ELIGIBLE', eligibility_outcome = 'ELIGIBLE',
       eligibility_evaluated_by = 'demo-reset', eligibility_evaluated_at = now()
  FROM candidate c WHERE c.id = a.candidate_id
   AND c.email IN ('marija@example.mk', 'nikola@example.mk');

COMMIT;

\echo ''
\echo '=== ready ==='
SELECT sp.code AS prog, a.application_code, a.status,
       c.first_name || ' ' || c.last_name AS candidate
  FROM application a
  JOIN candidate c ON c.id = a.candidate_id
  JOIN call_study_program csp ON csp.id = a.call_study_program_id
  JOIN study_program sp ON sp.id = csp.study_program_id
 ORDER BY sp.code, a.status, a.application_code;
