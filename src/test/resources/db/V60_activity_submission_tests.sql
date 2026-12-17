-- Tests for V60__activity_submission.sql (A42.2a) and V61__activity_submission_guard.sql
-- (A42.2b), including the V66 obligation constraint. Run by SqlScriptTest on a fresh,
-- fully migrated database. Dates are in 2098.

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

-- The admission and enrollment gates are not under test: two enrolled students are placed
-- with the triggers off. Everything after RESET runs against the real guards.
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
    (601, 'T60', 'Тест', 'Test', 3, 180),
    (602, 'T60b', 'Друга', 'Other', 3, 180);
SET session_replication_role = replica;
INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on, submission_deadline,
                  preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
VALUES (601, '2097/2098', 'Конкурс', 'Call', 'DRAFT', DATE '2097-10-01', TIMESTAMPTZ '2097-04-30 23:59+02',
        TIMESTAMPTZ '2097-05-15 12:00+02', TIMESTAMPTZ '2097-05-25 23:59+02', TIMESTAMPTZ '2097-06-10 12:00+02',
        TIMESTAMPTZ '2097-09-15 23:59+02');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (601, 601, 601, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship, identity_document_type, identity_document_number)
VALUES (601, 'Марко', 'Н', 'm60@e.mk', DATE '1997-09-03', 'MK', 'NATIONAL_ID', '6001'),
       (602, 'Бојан', 'П', 'b60@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '6002');
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
VALUES (601, 601, 601, 'T60-001', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00+02'),
       (602, 602, 601, 'T60-002', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00+02');
INSERT INTO doctoral_student (id, application_id, matriculation_number) VALUES (601, 601, 'M-T60-1'), (602, 602, 'M-T60-2');
RESET session_replication_role;

INSERT INTO app_user (id, username, password_hash, full_name, email, role, candidate_id, active) VALUES
    (6001, 'stud60',  'x', 'Марко', 'm60@e.mk', 'CANDIDATE', 601, TRUE),
    (6002, 'bojan60', 'x', 'Бојан', 'b60@e.mk', 'CANDIDATE', 602, TRUE);
INSERT INTO app_user (id, username, password_hash, full_name, email, role, active) VALUES
    (6003, 'koord60', 'x', 'Координатор', 'k60@e.mk', 'COORDINATOR', TRUE),
    (6004, 'other60', 'x', 'Друг координатор', 'o60@e.mk', 'COORDINATOR', TRUE);
INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by) VALUES (6003, 601, 'test'), (6004, 602, 'test');

-- V71: use these same enrolled students to check the semester record.
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord60';
SET app.transition_note = '';
SELECT expect_reject('student_semester_guard_tg: a change needs a reason',
  $$UPDATE doctoral_student SET current_semester=2 WHERE id=601$$);
SET app.transition_note = 'Registration';
SELECT expect_accept('student_semester_guard_tg: record semester III',
  $$UPDATE doctoral_student SET current_semester=3 WHERE id=601$$);
SELECT expect_true('student_semester_change_student_fk: audit and year',
  (SELECT count(*)=1 FROM student_semester_change h JOIN doctoral_student s ON s.id=h.student_id
    WHERE h.student_id=601 AND h.from_semester=1 AND h.to_semester=3 AND s.current_study_year=2
    AND h.actor_user='koord60' AND h.note='Registration'));
SELECT expect_reject('student_semester_range_ck: beyond semester VI',
  $$UPDATE doctoral_student SET current_semester=7 WHERE id=601$$);
SET app.actor_user = 'stud60';
SELECT expect_reject('student_semester_guard_tg: wrong actor',
  $$UPDATE doctoral_student SET current_semester=4 WHERE id=601$$);
SET app.transition_note = '';

-- The obligations every programme shares (V79)
CREATE TEMP VIEW d AS SELECT code, id FROM activity_definition;

-- Events: open КОНФ-1, СЕМ-1, КОНФ-2 and a second КОНФ-1, each shared by every programme.
INSERT INTO activity_event (id, definition_id, academic_year, submission_deadline) VALUES
    (6011, (SELECT id FROM d WHERE code = 'КОНФ-1'), '2098/2099', TIMESTAMPTZ '2098-03-01 23:59+01'),
    (6012, (SELECT id FROM d WHERE code = 'СЕМ-1'),  '2098/2099', TIMESTAMPTZ '2098-03-01 23:59+01'),
    (6013, (SELECT id FROM d WHERE code = 'КОНФ-2'), '2098/2099', TIMESTAMPTZ '2098-03-01 23:59+01'),
    (6014, (SELECT id FROM d WHERE code = 'КОНФ-1'), '2099/2100', TIMESTAMPTZ '2099-03-01 23:59+01');
SET app.actor_role = 'SP_COUNCIL';
SET app.actor_user = 'koord60';
UPDATE activity_event SET status = 'OPEN' WHERE id IN (6011, 6012, 6013, 6014);

\echo ''
\echo '=================== activity_submission_guard_tg: creating a draft ==================='
SELECT expect_reject('activity_submission_guard_tg: a submission cannot be inserted already SUBMITTED',
  $$INSERT INTO activity_submission (doctoral_student_id, event_id, title, status) VALUES (601, 6011, 'Т', 'SUBMITTED')$$);
SELECT expect_accept('activity_submission_guard_tg: a draft to a shared event (V79)',
  $$INSERT INTO activity_submission (id, doctoral_student_id, event_id, title) VALUES (6101, 601, 6011, 'Преглед на литературата')$$);
SELECT expect_reject('activity_submission_one_live_uq: a second live пријава to the same event',
  $$INSERT INTO activity_submission (doctoral_student_id, event_id, title) VALUES (601, 6011, 'Втора')$$);

\echo ''
\echo '=================== activity_submission_guard_tg: who moves it ==================='
SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'bojan60';
SELECT expect_reject('activity_submission_guard_tg: another student cannot submit it',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6101$$);
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord60';
SELECT expect_reject('activity_submission_guard_tg: the organiser has no submit edge',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6101$$);
SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'stud60';
SELECT expect_accept('activity_submission_guard_tg: the student submits their own',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6101$$);
SELECT expect_reject('activity_submission_guard_tg: the title is fixed once submitted',
  $$UPDATE activity_submission SET title = 'Друго' WHERE id = 6101$$);
SELECT expect_reject('activity_submission_guard_tg: the event is fixed',
  $$UPDATE activity_submission SET event_id = 6014 WHERE id = 6101$$);

SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord60';
SET app.transition_note = '';
SELECT expect_reject('activity_submission_guard_tg: a return needs a reason',
  $$UPDATE activity_submission SET status = 'RETURNED' WHERE id = 6101$$);
SET app.transition_note = 'Недостасува потпис на образецот O11-ГК.';
SELECT expect_accept('activity_submission_guard_tg: returned with a reason',
  $$UPDATE activity_submission SET status = 'RETURNED' WHERE id = 6101$$);
RESET app.transition_note;
SELECT expect_true('activity_submission_status_change: the return is recorded with its reason',
  (SELECT count(*) = 1 FROM activity_submission_status_change
    WHERE submission_id = 6101 AND to_status = 'RETURNED' AND note LIKE 'Недостасува%' AND actor_user = 'koord60'));

SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'stud60';
SELECT expect_accept('activity_submission_guard_tg: a returned one can be corrected',
  $$UPDATE activity_submission SET title = 'Преглед на литературата (корегиран)' WHERE id = 6101$$);
SELECT expect_accept('activity_submission_guard_tg: and resubmitted',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6101$$);
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'other60';
SELECT expect_reject('activity_submission_guard_tg: a coordinator of another programme does not accept the student''s пријава (V79)',
  $$UPDATE activity_submission SET status = 'ACCEPTED', agenda_position = 1 WHERE id = 6101$$);
SET app.actor_user = 'koord60';
SELECT expect_accept('activity_submission_guard_tg: the organiser of the student''s programme accepts it',
  $$UPDATE activity_submission SET status = 'ACCEPTED', agenda_position = 1 WHERE id = 6101$$);

\echo ''
\echo '=================== activity_submission_guard_tg: the window ==================='
INSERT INTO activity_submission (id, doctoral_student_id, event_id, title) VALUES (6102, 602, 6011, 'Бојан');
UPDATE activity_event SET status = 'CLOSED' WHERE id = 6011;
SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'bojan60';
SELECT expect_reject('activity_submission_guard_tg: no submitting once the event is closed',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6102$$);
SELECT expect_accept('activity_submission_guard_tg: withdrawing is not windowed',
  $$UPDATE activity_submission SET status = 'WITHDRAWN' WHERE id = 6102$$);
SELECT expect_reject('activity_submission_guard_tg: WITHDRAWN is final',
  $$UPDATE activity_submission SET status = 'DRAFT' WHERE id = 6102$$);

\echo ''
\echo '=================== activity_submission_guard_tg: member-only edges wait for A42.3 ==================='
INSERT INTO activity_submission_allowed_transition (from_status, to_status, actor_role, member_only)
VALUES ('ACCEPTED', 'PASSED', 'MENTOR', TRUE);
SET app.actor_role = 'MENTOR';
SET app.actor_user = 'koord60';
SELECT expect_reject('activity_submission_guard_tg: a member-only edge is refused without a commission',
  $$UPDATE activity_submission SET status = 'PASSED' WHERE id = 6101$$);
DELETE FROM activity_submission_allowed_transition WHERE member_only;

\echo ''
\echo '=================== activity_submission_content_tg (V61) ==================='
SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'stud60';
INSERT INTO activity_submission (id, doctoral_student_id, event_id, title, page_count) VALUES (6103, 601, 6012, 'Семинарски труд', 5);
SELECT expect_reject('activity_submission_content_tg: a СЕМ-1 paper of 5 pages is not „над 5“',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6103$$);
UPDATE activity_submission SET page_count = 6 WHERE id = 6103;
SELECT expect_accept('activity_submission_content_tg: 6 pages pass',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6103$$);

INSERT INTO activity_submission (id, doctoral_student_id, event_id, title) VALUES (6104, 601, 6013, 'КОНФ-2');
SELECT expect_reject('activity_submission_content_tg: КОНФ-2 without the seminar paper',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6104$$);
UPDATE activity_submission SET prerequisite_submission_id = 6103 WHERE id = 6104;
SELECT expect_reject('activity_submission_content_tg: the seminar paper is not reviewed yet',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6104$$);
-- Bojan's reviewed СЕМ-1, placed directly: the review edges are the commission's (A42.4).
SET session_replication_role = replica;
INSERT INTO activity_submission (id, doctoral_student_id, event_id, definition_id, title, page_count, status)
SELECT 6105, 602, e.id, e.definition_id, 'Бојанов семинар', 8, 'REVIEWED' FROM activity_event e WHERE e.id = 6012;
UPDATE activity_submission SET status = 'REVIEWED' WHERE id = 6103;
RESET session_replication_role;
UPDATE activity_submission SET prerequisite_submission_id = 6105 WHERE id = 6104;
SELECT expect_reject('activity_submission_content_tg: another student''s reviewed paper does not count',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6104$$);
UPDATE activity_submission SET prerequisite_submission_id = 6103 WHERE id = 6104;
SELECT expect_accept('activity_submission_content_tg: the student''s own reviewed seminar paper',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6104$$);

INSERT INTO activity_submission (id, doctoral_student_id, event_id, title, prerequisite_submission_id)
VALUES (6106, 601, 6014, 'КОНФ-1 повторно', 6103);
SELECT expect_reject('activity_submission_content_tg: КОНФ-1 has no prerequisite to name',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6106$$);
UPDATE activity_submission SET prerequisite_submission_id = NULL WHERE id = 6106;
SELECT expect_constraint('activity_submission_one_obligation_uq',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6106$$);

SELECT expect_true('activity_submission_definition_tg: a draft gets the definition of its event',
  (SELECT s.definition_id = e.definition_id FROM activity_submission s JOIN activity_event e ON e.id = s.event_id
    WHERE s.id = 6106));
-- activity_submission_event_fk references the event and definition together (activity_event_id_definition_uq).
SELECT expect_constraint('activity_submission_event_fk',
  $$UPDATE activity_submission SET definition_id = (SELECT id FROM d WHERE code = 'СЕМ-1') WHERE id = 6106$$);

\echo ''
\echo '=================== constraints ==================='
SELECT expect_reject('activity_submission_title_ck: a blank title',
  $$INSERT INTO activity_submission (doctoral_student_id, event_id, title) VALUES (602, 6014, '  ')$$);
SELECT expect_reject('activity_submission_pages_ck: zero pages',
  $$INSERT INTO activity_submission (doctoral_student_id, event_id, title, page_count) VALUES (602, 6014, 'Т', 0)$$);
SELECT expect_reject('activity_submission_agenda_ck: position zero',
  $$UPDATE activity_submission SET agenda_position = 0 WHERE id = 6106$$);
SELECT expect_reject('activity_submission_agenda_uq: two candidates in one place on the agenda',
  $$SET CONSTRAINTS activity_submission_agenda_uq IMMEDIATE;
    INSERT INTO activity_submission (doctoral_student_id, event_id, title, agenda_position) VALUES (602, 6014, 'А', 1);
    UPDATE activity_submission SET agenda_position = 1 WHERE id = 6106$$);
SELECT expect_reject('activity_submission_student_fk: an unknown student',
  $$INSERT INTO activity_submission (doctoral_student_id, event_id, title) VALUES (999999, 6014, 'Т')$$);
SELECT expect_reject('activity_submission_event_fk: an unknown event',
  $$INSERT INTO activity_submission (doctoral_student_id, event_id, title) VALUES (602, 999999, 'Т')$$);
SELECT expect_reject('activity_submission_status_fk: an unknown status',
  $$UPDATE activity_submission SET status = 'LOST' WHERE id = 6106$$);
SELECT expect_reject('activity_submission_prerequisite_fk: an unknown prerequisite',
  $$UPDATE activity_submission SET prerequisite_submission_id = 999999 WHERE id = 6106$$);
SELECT expect_reject('activity_submission_status_sort_uq: two statuses in one place',
  $$INSERT INTO activity_submission_status (code, sort_order) VALUES ('X', 1)$$);
SELECT expect_reject('activity_submission_transition_from_fk: an unknown from-status',
  $$INSERT INTO activity_submission_allowed_transition (from_status, to_status, actor_role) VALUES ('X', 'SUBMITTED', 'DEAN')$$);
SELECT expect_reject('activity_submission_transition_to_fk: an unknown to-status',
  $$INSERT INTO activity_submission_allowed_transition (from_status, to_status, actor_role) VALUES ('DRAFT', 'X', 'DEAN')$$);
SELECT expect_reject('activity_submission_transition_role_fk: an unknown role',
  $$INSERT INTO activity_submission_allowed_transition (from_status, to_status, actor_role) VALUES ('DRAFT', 'SUBMITTED', 'NOBODY')$$);
SELECT expect_reject('activity_submission_transition_kind_ck: an unknown kind',
  $$INSERT INTO activity_submission_allowed_transition (from_status, to_status, actor_role, kind) VALUES ('DRAFT', 'SUBMITTED', 'DEAN', 'X')$$);
SELECT expect_reject('activity_submission_transition_no_self_ck: a self-loop',
  $$INSERT INTO activity_submission_allowed_transition (from_status, to_status, actor_role) VALUES ('DRAFT', 'DRAFT', 'DEAN')$$);
SELECT expect_reject('activity_submission_transition_uq: the same both-kinds edge twice',
  $$INSERT INTO activity_submission_allowed_transition (from_status, to_status, actor_role) VALUES ('DRAFT', 'SUBMITTED', 'CANDIDATE')$$);
SELECT expect_reject('activity_submission_change_submission_fk: history of an unknown submission',
  $$INSERT INTO activity_submission_status_change (submission_id, from_status, to_status, actor_role, actor_user) VALUES (999999, 'DRAFT', 'SUBMITTED', 'CANDIDATE', 'x')$$);
SELECT expect_reject('activity_submission_change_from_fk: an unknown from-status',
  $$INSERT INTO activity_submission_status_change (submission_id, from_status, to_status, actor_role, actor_user) VALUES (6106, 'X', 'SUBMITTED', 'CANDIDATE', 'x')$$);
SELECT expect_reject('activity_submission_change_to_fk: an unknown to-status',
  $$INSERT INTO activity_submission_status_change (submission_id, from_status, to_status, actor_role, actor_user) VALUES (6106, 'DRAFT', 'X', 'CANDIDATE', 'x')$$);
SELECT expect_reject('activity_submission_change_role_fk: an unknown role',
  $$INSERT INTO activity_submission_status_change (submission_id, from_status, to_status, actor_role, actor_user) VALUES (6106, 'DRAFT', 'SUBMITTED', 'NOBODY', 'x')$$);
SELECT expect_reject('activity_submission_change_no_self_ck: a change to the same status',
  $$INSERT INTO activity_submission_status_change (submission_id, from_status, to_status, actor_role, actor_user) VALUES (6106, 'DRAFT', 'DRAFT', 'CANDIDATE', 'x')$$);

-- The commission owns this outcome (A42.5). A later event remains available for a retake.
SET session_replication_role = replica;
UPDATE activity_submission SET status = 'NOT_PASSED' WHERE id = 6101;
RESET session_replication_role;
SELECT expect_accept('activity_submission_one_obligation_uq: NOT_PASSED releases the obligation',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 6106$$);
