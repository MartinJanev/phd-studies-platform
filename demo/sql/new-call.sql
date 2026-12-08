-- new-call.sql — create a конкурс that is ready to publish, in one command.
--
--   docker exec -i phd-db psql -U phd -d phd -v year="'2028/2029'" -v start=2028 < demo/sql/new-call.sql
--
-- Defaults to 2029/2030 if you pass nothing:
--
--   docker exec -i phd-db psql -U phd -d phd < demo/sql/new-call.sql
--
-- It creates the конкурс as a DRAFT with both study programmes, their required documents and
-- an accredited mentor on each — which is the whole point. V15 refuses to publish a конкурс
-- whose programmes have no accredited mentors (Art. 20(3)), so a конкурс you build by hand in
-- the form cannot be published until you have done all of that anyway. This does the tedious
-- part and leaves you the interesting one: pressing Објави in front of an audience.
--
-- Deadlines are generated in the legal order (Art. 30), and publication lands more than five
-- months before teaching starts so Art. 20(4) is satisfied when you publish it.

\set ON_ERROR_STOP on
\if :{?year}
\else
  \set year '''2029/2030'''
  \set start 2029
\endif

BEGIN;

INSERT INTO call (academic_year, name, name_en, status, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline,
                  final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
VALUES (:year,
        'Конкурс за запишување на трет циклус студии ' || :year,
        'Call for third-cycle studies ' || :year,
        'DRAFT',
        make_date(:start, 10, 1),
        make_timestamptz(:start, 4, 30, 23, 59, 0),
        make_timestamptz(:start, 5, 15, 12,  0, 0),
        make_timestamptz(:start, 5, 25, 23, 59, 0),
        make_timestamptz(:start, 6, 10, 12,  0, 0),
        make_timestamptz(:start, 9, 15, 23, 59, 0),
        'Факултет за информатички науки и компјутерско инженерство, УКИМ',
        'Просечен успех од претходното образование, релевантност на истражувачкиот интерес и претходно истражувачко искуство.');

-- Both programmes. ИНФ grants the Art. 21 exception at 7.50 and КНИ does not, so a конкурс
-- made this way can demonstrate the same contrast as the seeded one.
INSERT INTO call_study_program (call_id, study_program_id, available_slots, tuition_amount,
                                tuition_currency, ects_min, ects_min_integrated, gpa_min,
                                gpa_min_exception, english_level_min, gpa_exception_conditions)
SELECT c.id, sp.id, v.slots, 60000, 'MKD', 300, 360, 8.00, v.exception, 'B2', v.conditions
  FROM call c
  CROSS JOIN (VALUES ('INF', 2, 7.50, 'Најмалку еден објавен научен труд од областа на студиската програма.'),
                     ('KNI', 15, NULL, NULL)) AS v(code, slots, exception, conditions)
  JOIN study_program sp ON sp.code = v.code
 WHERE c.academic_year = :year;

-- Art. 25's checklist, copied from whichever конкурс already has one.
INSERT INTO call_study_program_required_document (call_study_program_id, document_type_code, mandatory)
SELECT new_csp.id, r.document_type_code, bool_or(r.mandatory)
  FROM call_study_program new_csp
  JOIN call c ON c.id = new_csp.call_id AND c.academic_year = :year
  JOIN call_study_program old_csp ON old_csp.study_program_id = new_csp.study_program_id
                                 AND old_csp.call_id <> new_csp.call_id
  JOIN call_study_program_required_document r ON r.call_study_program_id = old_csp.id
 GROUP BY new_csp.id, r.document_type_code;

-- Art. 20(3): the конкурс is tied to a list of accredited mentors with free places. Without
-- this, V15 refuses publication — which is worth saying out loud if anyone asks. Since V47
-- the Стручен совет (strucen) also confirms each list on its board screen first (Art. 8).
INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots)
SELECT csp.id, m.id, 3
  FROM call_study_program csp
  JOIN call c ON c.id = csp.call_id AND c.academic_year = :year
  CROSS JOIN (SELECT id FROM mentor WHERE active ORDER BY id LIMIT 1) m;

COMMIT;

\echo ''
\echo '=== created, as a DRAFT — publish it from Конкурси when you are ready ==='
SELECT c.academic_year, c.status, sp.code AS programme, csp.available_slots AS places,
       csp.gpa_min_exception AS art21_exception,
       (SELECT count(*) FROM call_study_program_mentor m WHERE m.call_study_program_id = csp.id) AS mentors,
       (SELECT count(*) FROM call_study_program_required_document d WHERE d.call_study_program_id = csp.id) AS required_docs
  FROM call c
  JOIN call_study_program csp ON csp.call_id = c.id
  JOIN study_program sp ON sp.id = csp.study_program_id
 WHERE c.academic_year = :year
 ORDER BY sp.code;
