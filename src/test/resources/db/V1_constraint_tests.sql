-- Constraint tests for V1__initial_schema.sql
--
-- Asserts that the DATABASE rejects each violation — not that a service does.
-- See docs/notes/guard-bypass-in-magisterski.md for why the database is the layer
-- that matters: an application-layer guard is bypassed by adding a method beside it.
--
-- REQUIRES A FRESH DATABASE. The seed uses explicit ids and is not idempotent;
-- re-running against a dirty database produces meaningless results.
--
--   docker run -d --name phd-db -e POSTGRES_PASSWORD=test -e POSTGRES_DB=phd_test \
--     -p 55432:5432 postgres:17
--   psql -f src/main/resources/db/migration/V1__initial_schema.sql
--   psql -f src/test/resources/db/V1_constraint_tests.sql
--
-- INTERIM FORM. These become JUnit 5 + Spring Boot Test against a real
-- Postgres once the Maven skeleton exists (blocked on the groupId decision). The
-- assertions transfer as-is; only the harness changes.
--
-- Verified 2026-07-16 on PostgreSQL 17.10: 40 passed, 0 failed.

-- Constraint tests for V1__initial_schema.sql
-- Each test asserts the DATABASE rejects (or accepts) a statement.

CREATE OR REPLACE FUNCTION expect_reject(p_label text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
    BEGIN
        EXECUTE p_sql;
    EXCEPTION WHEN others THEN
        IF SQLSTATE LIKE '42%' THEN RETURN 'FAIL   ' || p_label || '   <-- the test SQL itself is broken (' || SQLERRM || ')'; END IF; RETURN 'PASS   ' || p_label;
    END;
    RETURN 'FAIL   ' || p_label || '   <-- ACCEPTED but must be REJECTED';
END; $$;

CREATE OR REPLACE FUNCTION expect_accept(p_label text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
    BEGIN
        EXECUTE p_sql;
    EXCEPTION WHEN others THEN
        RETURN 'FAIL   ' || p_label || '   <-- REJECTED (' || SQLERRM || ')';
    END;
    RETURN 'PASS   ' || p_label;
END; $$;

-- ---------------------------------------------------------------- seed
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
  (1, 'INF', 'Информатика', 'Informatics', 3, 180),
  (2, 'KNI', 'Компјутерски науки и инженерство', 'Computer Science and Engineering', 3, 180);

INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline,
                  final_list_date, enrollment_deadline, selection_criteria)
VALUES (1, '2026/2027',
        'Конкурс за запишување студенти на трет циклус студии – докторски студии на УКИМ',
        'Call for enrolment in third cycle studies - doctoral studies at UKIM',
        'PUBLISHED', DATE '2026-03-01', DATE '2026-10-01',
        TIMESTAMPTZ '2026-04-30 23:59:59+02',
        TIMESTAMPTZ '2026-05-15 12:00:00+02',
        TIMESTAMPTZ '2026-05-25 23:59:59+02',
        TIMESTAMPTZ '2026-06-10 12:00:00+02',
        TIMESTAMPTZ '2026-09-15 23:59:59+02', 'Просек и релевантност на истражувачкиот интерес.');

-- Информатика grants the Art. 21 exception; КНИ does not.
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, gpa_min_exception, english_level_min,
                                gpa_exception_conditions)
VALUES (1, 1, 1, 10, 60000.00, 300, 360, 8.00, 7.50, 'B2', 'Објавен научен труд од областа.'),
       (2, 1, 2, 15, 60000.00, 300, 360, 8.00, NULL, 'B2', NULL);

INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
VALUES (1, 'Ана', 'Стојанова', 'ana@example.mk', DATE '1998-04-12', 'MK', 'NATIONAL_ID', '1204998455012'),
       (2, 'John', 'Smith', 'john@example.com', DATE '1997-01-05', 'GB', 'PASSPORT', 'GB9912345');

INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
VALUES (1, 1, 1, 'INF-2026-0001', 'SUBMITTED', TIMESTAMPTZ '2026-04-20 10:00:00+02');

-- Explicit ids above do NOT advance an IDENTITY sequence; realign before testing.
SELECT setval(pg_get_serial_sequence('study_program','id'),      (SELECT max(id) FROM study_program));
SELECT setval(pg_get_serial_sequence('call','id'),               (SELECT max(id) FROM call));
SELECT setval(pg_get_serial_sequence('call_study_program','id'), (SELECT max(id) FROM call_study_program));
SELECT setval(pg_get_serial_sequence('candidate','id'),          (SELECT max(id) FROM candidate));
SELECT setval(pg_get_serial_sequence('application','id'),        (SELECT max(id) FROM application));

\echo ''
\echo '=================== study_program (Art. 33(1)) ==================='
SELECT expect_reject('duration_years < 3 rejected',
  $$INSERT INTO study_program (code,name,name_en,duration_years,total_ects) VALUES ('X','x','x',2,180)$$);
SELECT expect_reject('total_ects < 180 rejected',
  $$INSERT INTO study_program (code,name,name_en,duration_years,total_ects) VALUES ('X','x','x',3,120)$$);
SELECT expect_reject('duplicate programme code rejected',
  $$INSERT INTO study_program (code,name,name_en,duration_years,total_ects) VALUES ('INF','x','x',3,180)$$);

\echo ''
\echo '=================== call (Art. 20, Art. 30) ==================='
SELECT expect_reject('published < 5 months before teaching rejected (Art 20(4))',
  $$INSERT INTO call (academic_year,name,name_en,status,published_on,teaching_starts_on,
       submission_deadline,preliminary_list_date,appeal_deadline,final_list_date,enrollment_deadline, selection_criteria)
     VALUES ('2027/2028','k','k','PUBLISHED', DATE '2027-08-01', DATE '2027-10-01',
       '2027-08-10+02','2027-08-20+02','2027-08-25+02','2027-09-01+02','2027-09-20+02', 'Просек и релевантност на истражувачкиот интерес.')$$);
SELECT expect_accept('published exactly 5 months before teaching accepted (boundary)',
  $$INSERT INTO call (academic_year,name,name_en,status,published_on,teaching_starts_on,
       submission_deadline,preliminary_list_date,appeal_deadline,final_list_date,enrollment_deadline, selection_criteria)
     VALUES ('2028/2029','k','k','PUBLISHED', DATE '2028-05-01', DATE '2028-10-01',
       '2028-06-10+02','2028-06-20+02','2028-06-25+02','2028-07-01+02','2028-09-20+02', 'Просек и релевантност на истражувачкиот интерес.')$$);
SELECT expect_reject('out-of-order deadlines rejected (appeal before prelim list)',
  $$INSERT INTO call (academic_year,name,name_en,status,published_on,teaching_starts_on,
       submission_deadline,preliminary_list_date,appeal_deadline,final_list_date,enrollment_deadline, selection_criteria)
     VALUES ('2029/2030','k','k','PUBLISHED', DATE '2029-03-01', DATE '2029-10-01',
       '2029-04-30+02','2029-05-15+02','2029-05-01+02','2029-06-10+02','2029-09-15+02', 'Просек и релевантност на истражувачкиот интерес.')$$);
SELECT expect_reject('bad academic_year format rejected',
  $$INSERT INTO call (academic_year,name,name_en,status,published_on,teaching_starts_on,
       submission_deadline,preliminary_list_date,appeal_deadline,final_list_date,enrollment_deadline)
     VALUES ('2026-2027','k','k','DRAFT', NULL, DATE '2030-10-01',
       '2030-04-30+02','2030-05-15+02','2030-05-25+02','2030-06-10+02','2030-09-15+02')$$);
SELECT expect_reject('second конкурс in same academic year rejected (FLAGGED ASSUMPTION)',
  $$INSERT INTO call (academic_year,name,name_en,status,published_on,teaching_starts_on,
       submission_deadline,preliminary_list_date,appeal_deadline,final_list_date,enrollment_deadline)
     VALUES ('2026/2027','k2','k2','DRAFT', NULL, DATE '2026-10-01',
       '2026-04-30+02','2026-05-15+02','2026-05-25+02','2026-06-10+02','2026-09-15+02')$$);
SELECT expect_reject('PUBLISHED конкурс without published_on rejected',
  $$INSERT INTO call (academic_year,name,name_en,status,published_on,teaching_starts_on,
       submission_deadline,preliminary_list_date,appeal_deadline,final_list_date,enrollment_deadline, selection_criteria)
     VALUES ('2031/2032','k','k','PUBLISHED', NULL, DATE '2031-10-01',
       '2031-04-30+02','2031-05-15+02','2031-05-25+02','2031-06-10+02','2031-09-15+02', 'Просек и релевантност на истражувачкиот интерес.')$$);
SELECT expect_reject('unknown call status rejected',
  $$UPDATE call SET status='OPEN' WHERE id=1$$);

\echo ''
\echo '=================== call_study_program (Art. 20(5), Art. 21) ==================='
SELECT expect_reject('available_slots = 0 rejected (Art 20(5))',
  $$INSERT INTO call_study_program (call_id,study_program_id,available_slots,tuition_amount,
       ects_min,ects_min_integrated,gpa_min,english_level_min)
     VALUES (1,1,0,1000,300,360,8.00,'B2')$$);
SELECT expect_reject('same programme twice in one конкурс rejected',
  $$INSERT INTO call_study_program (call_id,study_program_id,available_slots,tuition_amount,
       ects_min,ects_min_integrated,gpa_min,english_level_min)
     VALUES (1,1,5,1000,300,360,8.00,'B2')$$);
SELECT expect_reject('gpa exception STRICTER than rule rejected (8.50 > 8.00)',
  $$UPDATE call_study_program SET gpa_min_exception = 8.50 WHERE id = 1$$);
SELECT expect_accept('gpa exception looser than rule accepted (7.50 <= 8.00)',
  $$UPDATE call_study_program SET gpa_min_exception = 7.50 WHERE id = 1$$);
-- V48, Art. 21: the exception comes with the совет's conditions, stated
SELECT expect_reject('an exception floor without its conditions rejected (csp_gpa_exception_conditions_ck)',
  $$UPDATE call_study_program SET gpa_min_exception = 7.50, gpa_exception_conditions = NULL WHERE id = 1$$);
SELECT expect_reject('nor with blank conditions',
  $$UPDATE call_study_program SET gpa_exception_conditions = '   ' WHERE id = 1$$);
SELECT expect_accept('no floor needs no conditions',
  $$UPDATE call_study_program SET gpa_min_exception = NULL, gpa_exception_conditions = NULL WHERE id = 2$$);
SELECT expect_reject('gpa_min out of 5..10 scale rejected',
  $$UPDATE call_study_program SET gpa_min = 11.00 WHERE id = 1$$);
SELECT expect_reject('slots for a deleted конкурс: FK enforced',
  $$INSERT INTO call_study_program (call_id,study_program_id,available_slots,tuition_amount,
       ects_min,ects_min_integrated,gpa_min,english_level_min)
     VALUES (999,1,5,1000,300,360,8.00,'B2')$$);

\echo ''
\echo '=================== candidate (Art. 24) ==================='
SELECT expect_accept('foreign candidate with PASSPORT accepted (Art 24)',
  $$INSERT INTO candidate (first_name,last_name,email,date_of_birth,citizenship,
       identity_document_type,identity_document_number)
     VALUES ('Marco','Rossi','marco@example.it', DATE '1996-02-02','IT','PASSPORT','IT8811223')$$);
SELECT expect_reject('duplicate email in different case rejected (Ana@ vs ana@)',
  $$INSERT INTO candidate (first_name,last_name,email,date_of_birth,citizenship,
       identity_document_type,identity_document_number)
     VALUES ('Друга','Личност','ANA@example.mk', DATE '1990-01-01','MK','NATIONAL_ID','0101990455011')$$);
SELECT expect_reject('duplicate identity document rejected',
  $$INSERT INTO candidate (first_name,last_name,email,date_of_birth,citizenship,
       identity_document_type,identity_document_number)
     VALUES ('Друга','Личност','druga@example.mk', DATE '1990-01-01','MK','NATIONAL_ID','1204998455012')$$);
SELECT expect_reject('unknown identity document type rejected',
  $$INSERT INTO candidate (first_name,last_name,email,date_of_birth,citizenship,
       identity_document_type,identity_document_number)
     VALUES ('X','Y','xy@example.mk', DATE '1990-01-01','MK','DRIVING_LICENCE','123')$$);
SELECT expect_reject('lowercase citizenship code rejected',
  $$INSERT INTO candidate (first_name,last_name,email,date_of_birth,citizenship,
       identity_document_type,identity_document_number)
     VALUES ('X','Y','xy2@example.mk', DATE '1990-01-01','mk','NATIONAL_ID','999')$$);

\echo ''
\echo '=================== application (Art. 25, 26(3), 30) ==================='
SELECT expect_reject('duplicate шифра/код rejected (Art 26(3) anonymisation key)',
  $$INSERT INTO application (candidate_id,call_study_program_id,application_code,status,submitted_at)
     VALUES (2,2,'INF-2026-0001','SUBMITTED','2026-04-21 10:00+02')$$);
SELECT expect_accept('same candidate may apply to the OTHER programme',
  $$INSERT INTO application (candidate_id,call_study_program_id,application_code,status,submitted_at)
     VALUES (1,2,'KNI-2026-0001','SUBMITTED','2026-04-21 10:00+02')$$);
SELECT expect_reject('same candidate twice to the SAME programme rejected',
  $$INSERT INTO application (candidate_id,call_study_program_id,application_code,status,submitted_at)
     VALUES (1,1,'INF-2026-9999','SUBMITTED','2026-04-21 10:00+02')$$);
SELECT expect_reject('SUBMITTED without шифра/код rejected (anonymisation not optional)',
  $$INSERT INTO application (candidate_id,call_study_program_id,application_code,status,submitted_at)
     VALUES (2,1,NULL,'SUBMITTED','2026-04-21 10:00+02')$$);
SELECT expect_reject('DRAFT carrying a шифра/код rejected',
  $$INSERT INTO application (candidate_id,call_study_program_id,application_code,status,submitted_at)
     VALUES (2,1,'INF-2026-0002','DRAFT',NULL)$$);
SELECT expect_accept('DRAFT with no code and no submitted_at accepted',
  $$INSERT INTO application (candidate_id,call_study_program_id,application_code,status,submitted_at)
     VALUES (2,1,NULL,'DRAFT',NULL)$$);
SELECT expect_reject('unknown application status rejected',
  $$UPDATE application SET status='ACCEPTED' WHERE id=1$$);
SELECT expect_reject('шифра/код mutation after issue rejected (Art 26(3), trigger)',
  $$UPDATE application SET application_code='INF-2026-XXXX' WHERE id=1$$);

\echo ''
\echo '=================== deadlines are hard (Art. 30, trigger) ==================='
SELECT expect_reject('submission AFTER deadline rejected (Art 30, cross-table trigger)',
  $$INSERT INTO application (candidate_id,call_study_program_id,application_code,status,submitted_at)
     VALUES (2,2,'KNI-2026-0002','SUBMITTED','2026-05-01 10:00+02')$$);
SELECT expect_accept('submission BEFORE deadline accepted',
  $$INSERT INTO application (candidate_id,call_study_program_id,application_code,status,submitted_at)
     VALUES ((SELECT id FROM candidate WHERE email='marco@example.it'),2,'KNI-2026-0003','SUBMITTED','2026-04-29 10:00+02')$$);
SELECT expect_reject('moving submitted_at past the deadline by UPDATE rejected',
  $$UPDATE application SET submitted_at='2026-06-01 10:00+02' WHERE id=1$$);

-- Art. 20: a конкурс still in DRAFT accepts nothing.
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline,
                  final_list_date, enrollment_deadline)
VALUES (9, '2032/2033','draft call','draft call','DRAFT', NULL, DATE '2032-10-01',
        '2032-04-30+02','2032-05-15+02','2032-05-25+02','2032-06-10+02','2032-09-15+02');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (9, 9, 1, 5, 1000, 300, 360, 8.00, 'B2');

SELECT expect_reject('submission to a DRAFT конкурс rejected (Art 20)',
  $$INSERT INTO application (candidate_id,call_study_program_id,application_code,status,submitted_at)
     VALUES (2,9,'DRF-2032-0001','SUBMITTED','2032-04-01 10:00+02')$$);

\echo ''
\echo '=================== prior_education (Art. 21) ==================='
SELECT expect_accept('cycle I + cycle II rows accepted',
  $$INSERT INTO prior_education (application_id,kind,institution,program_name,ects,gpa,taught_in_english,completed_on)
     VALUES (1,'FIRST_CYCLE','ФИНКИ','Информатика',180,8.50,false,DATE '2020-06-01'),
            (1,'SECOND_CYCLE','ФИНКИ','Информатика',120,9.10,true, DATE '2022-06-01')$$);
SELECT expect_reject('same cycle declared twice rejected (keeps збирно/посебно well-defined)',
  $$INSERT INTO prior_education (application_id,kind,institution,program_name,ects,gpa,taught_in_english,completed_on)
     VALUES (1,'FIRST_CYCLE','Друг','x',180,7.00,false,DATE '2019-06-01')$$);
SELECT expect_reject('gpa above 10 rejected',
  $$INSERT INTO prior_education (application_id,kind,institution,program_name,ects,gpa,taught_in_english,completed_on)
     VALUES (1,'INTEGRATED','x','x',360,10.50,false,DATE '2021-06-01')$$);
SELECT expect_reject('gpa below 5 rejected',
  $$INSERT INTO prior_education (application_id,kind,institution,program_name,ects,gpa,taught_in_english,completed_on)
     VALUES (1,'INTEGRATED','x','x',360,4.00,false,DATE '2021-06-01')$$);
SELECT expect_reject('negative ects rejected',
  $$INSERT INTO prior_education (application_id,kind,institution,program_name,ects,gpa,taught_in_english,completed_on)
     VALUES (1,'INTEGRATED','x','x',-10,8.00,false,DATE '2021-06-01')$$);
SELECT expect_reject('unknown education kind rejected',
  $$INSERT INTO prior_education (application_id,kind,institution,program_name,ects,gpa,taught_in_english,completed_on)
     VALUES (1,'BOOTCAMP','x','x',30,8.00,false,DATE '2021-06-01')$$);

\echo ''
\echo '=================== Art. 21 semantics: збирно vs посебно ==================='
-- U1 sums ECTS across cycles; U2 requires EVERY cycle to clear the bar.
SELECT
    a.application_code,
    SUM(pe.ects)                          AS ects_zbirno,
    csp.ects_min,
    SUM(pe.ects) >= csp.ects_min          AS u1_ects_ok,
    MIN(pe.gpa)                           AS gpa_worst_cycle,
    csp.gpa_min,
    MIN(pe.gpa) >= csp.gpa_min            AS u2_gpa_ok,
    bool_or(pe.taught_in_english)         AS u3_english_by_diploma
FROM application a
JOIN call_study_program csp ON csp.id = a.call_study_program_id
JOIN prior_education pe     ON pe.application_id = a.id
WHERE a.id = 1
GROUP BY a.application_code, csp.ects_min, csp.gpa_min;

\echo ''
\echo '-- Now weaken ONE cycle to 7.90: збирно still passes, посебно must fail --'
-- Application 1 is SUBMITTED, so since V29 its prior studies are frozen; this demonstration
-- edits one through the explicit admin override, the only path V29 leaves open.
BEGIN;
SET LOCAL app.admin_override = 'true';
UPDATE prior_education SET gpa = 7.90 WHERE application_id = 1 AND kind = 'FIRST_CYCLE';
COMMIT;
SELECT
    SUM(pe.ects) >= csp.ects_min AS u1_ects_ok_still,
    MIN(pe.gpa)                  AS gpa_worst_cycle,
    MIN(pe.gpa) >= csp.gpa_min   AS u2_gpa_ok,
    MIN(pe.gpa) >= csp.gpa_min_exception AS u2_ok_under_exception
FROM application a
JOIN call_study_program csp ON csp.id = a.call_study_program_id
JOIN prior_education pe     ON pe.application_id = a.id
WHERE a.id = 1
GROUP BY csp.ects_min, csp.gpa_min, csp.gpa_min_exception;

\echo ''
\echo '-- avg() would have HIDDEN this: a single average passes where посебно fails --'
SELECT round(avg(pe.gpa), 4) AS naive_single_gpa,
       round(avg(pe.gpa), 4) >= 8.00 AS naive_would_pass,
       min(pe.gpa) >= 8.00           AS art21_posebno_says
FROM prior_education pe WHERE pe.application_id = 1;

\echo ''
\echo '=================== cascade behaviour ==================='
SELECT expect_reject('deleting a candidate with applications rejected (ON DELETE RESTRICT)',
  $$DELETE FROM candidate WHERE id = 1$$);
