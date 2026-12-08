-- Constraint tests for V8__appeals.sql. Fresh DB, V1..V8 applied.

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
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES (1,'INF','Информатика','Informatics',3,180);
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline, selection_criteria)
VALUES (1,'2098/2099','Конкурс','Call','PUBLISHED', DATE '2098-03-01', DATE '2098-10-01',
        TIMESTAMPTZ '2098-04-30 23:59+02', TIMESTAMPTZ '2098-05-15 12:00+02', TIMESTAMPTZ '2098-05-25 23:59+02',
        TIMESTAMPTZ '2098-06-10 12:00+02', TIMESTAMPTZ '2098-09-15 23:59+02', 'Просек и релевантност на истражувачкиот интерес.');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min) VALUES (1,1,1,10,60000,300,360,8.00,'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship, identity_document_type, identity_document_number)
SELECT g,'C'||g,'T','c'||g||'@e.mk',DATE '1997-01-01','MK','NATIONAL_ID','9'||g FROM generate_series(1,3) g;
SELECT setval(pg_get_serial_sequence('candidate','id'),3);
-- app1 PRELIMINARY_REJECTED -> will appeal; app2 INELIGIBLE -> will appeal (D1); app3 DRAFT (cannot appeal)
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at) VALUES
  (1,1,1,'INF-0001','PRELIMINARY_REJECTED', TIMESTAMPTZ '2098-04-20 10:00+02'),
  (2,2,1,'INF-0002','INELIGIBLE',           TIMESTAMPTZ '2098-04-20 10:00+02'),
  (3,3,1, NULL,     'DRAFT',                 NULL);
SELECT setval(pg_get_serial_sequence('application','id'),3);

-- move app1 and app2 to APPEAL_SUBMITTED via the guarded transition (candidate acts)
SET app.actor_role='CANDIDATE'; SET app.actor_user='c1';
UPDATE application SET status='APPEAL_SUBMITTED' WHERE id=1;
SET app.actor_user='c2';
UPDATE application SET status='APPEAL_SUBMITTED' WHERE id=2;

\echo ''
\echo '=================== filing an appeal (Art 28) ==================='
SELECT expect_reject('appeal for a DRAFT application rejected (must be APPEAL_SUBMITTED)',
  $$INSERT INTO appeal (application_id, appeal_type_code, preliminary_status, rationale)
    VALUES (3,'RANKING','PRELIMINARY_REJECTED','...')$$);
SELECT expect_reject('appeal with an unknown type rejected',
  $$INSERT INTO appeal (application_id, appeal_type_code, preliminary_status, rationale)
    VALUES (1,'NONSENSE','PRELIMINARY_REJECTED','...')$$);
SELECT expect_reject('appeal with a non-appealable preliminary_status rejected',
  $$INSERT INTO appeal (application_id, appeal_type_code, preliminary_status, rationale)
    VALUES (1,'RANKING','ENROLLED','...')$$);
SELECT expect_accept('appeal on a PRELIMINARY_REJECTED application accepted',
  $$INSERT INTO appeal (id, application_id, appeal_type_code, preliminary_status, rationale)
    VALUES (1, 1,'RANKING','PRELIMINARY_REJECTED','Мислам дека рангирањето е погрешно.')$$);
SELECT expect_accept('appeal on an INELIGIBLE application accepted (D1)',
  $$INSERT INTO appeal (id, application_id, appeal_type_code, preliminary_status, rationale)
    VALUES (2, 2,'ELIGIBILITY','INELIGIBLE','Приложувам дополнителен доказ за англиски.')$$);
SELECT setval(pg_get_serial_sequence('appeal','id'),2);
SELECT expect_reject('a second appeal for the same application rejected (one per application)',
  $$INSERT INTO appeal (application_id, appeal_type_code, preliminary_status, rationale)
    VALUES (1,'PROCEDURAL','PRELIMINARY_REJECTED','...')$$);

\echo ''
\echo '=================== appeal evidence (прилози/докази) ==================='
SELECT expect_accept('attach a PDF of evidence accepted',
  $$INSERT INTO appeal_document (appeal_id, file_name, content_type, storage_ref)
    VALUES (1,'evidence.pdf','application/pdf','s3://x/ev.pdf')$$);
SELECT expect_reject('attach evidence in a disallowed format rejected',
  $$INSERT INTO appeal_document (appeal_id, file_name, content_type, storage_ref)
    VALUES (1,'ev.exe','application/x-msdownload','s3://x/ev.exe')$$);

\echo ''
\echo '=================== the decision, and its finality (Art 28(3)) ==================='
SELECT expect_reject('decision without a bearer/date rejected',
  $$UPDATE appeal SET decision='REJECTED' WHERE id=1$$);
SELECT expect_reject('an unknown decision value rejected',
  $$UPDATE appeal SET decision='MAYBE', decided_by='sovet', decided_at=now() WHERE id=1$$);
SELECT expect_accept('record the council decision (REJECTED) with bearer and date',
  $$UPDATE appeal SET decision='REJECTED', decision_rationale='Приговорот е неоснован.', decided_by='sovet.k', decided_at=now() WHERE id=1$$);
SELECT expect_reject('changing a recorded decision rejected (Art 28(3): final)',
  $$UPDATE appeal SET decision='ACCEPTED' WHERE id=1$$);
SELECT expect_reject('clearing a recorded decision rejected',
  $$UPDATE appeal SET decision=NULL WHERE id=1$$);
-- accepting the other appeal is a fresh first decision
SELECT expect_accept('record ACCEPTED on the other appeal',
  $$UPDATE appeal SET decision='ACCEPTED', decided_by='sovet.k', decided_at=now() WHERE id=2$$);

\echo ''
\echo '=================== appeals recorded ==================='
SELECT ap.id, a.application_code, ap.preliminary_status, ap.appeal_type_code, ap.decision
FROM appeal ap JOIN application a ON a.id=ap.application_id ORDER BY ap.id;
