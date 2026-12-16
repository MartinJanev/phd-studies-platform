-- Tests for V77__commission.sql (A42.3a–d): the commission tables, composition, proposal and
-- approval, and member_only edges on the submission guard. Run by SqlScriptTest on a fresh,
-- fully migrated database. Dates are in 2098.

CREATE OR REPLACE FUNCTION expect_reject(p_label text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
    BEGIN EXECUTE p_sql; EXCEPTION WHEN others THEN IF SQLSTATE LIKE '42%' THEN RETURN 'FAIL   ' || p_label || '   <-- the test SQL itself is broken (' || SQLERRM || ')'; END IF; RETURN 'PASS   ' || p_label; END;
    RETURN 'FAIL   ' || p_label || '   <-- ACCEPTED but must be REJECTED';
END; $$;

-- Like expect_reject, but the error message must contain p_msg: proves which rule refused it.
CREATE OR REPLACE FUNCTION expect_reject_msg(p_label text, p_msg text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
    BEGIN EXECUTE p_sql; EXCEPTION WHEN others THEN
        IF SQLERRM LIKE '%' || p_msg || '%' THEN RETURN 'PASS   ' || p_label; END IF;
        RETURN 'FAIL   ' || p_label || '   <-- rejected for another reason (' || SQLERRM || ')'; END;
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

-- ---------------------------------------------------------------- seed
-- Two enrolled students of programme 731 with mentors 731 and 732, placed with the admission
-- and enrollment gates off. Everything after RESET runs against the real guards.
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
    (731, 'T73', 'Тест', 'Test', 3, 180),
    (732, 'T73b', 'Друга', 'Other', 3, 180);
INSERT INTO professor (id, first_name, last_name, email, title) VALUES
    (731, 'Ана', 'Ментор', 'a73@finki.mk', 'проф. д-р'),
    (732, 'Борис', 'Ментор', 'b73@finki.mk', 'проф. д-р'),
    (733, 'Вера', 'Членка', 'v73@finki.mk', 'проф. д-р'),
    (734, 'Горан', 'Надвор', 'g73@finki.mk', 'проф. д-р');
INSERT INTO mentor (id, professor_id) VALUES (731, 731), (732, 732), (733, 733), (734, 734);
SET session_replication_role = replica;
INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on, submission_deadline,
                  preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
VALUES (731, '2097/2098', 'Конкурс', 'Call', 'DRAFT', DATE '2097-10-01', TIMESTAMPTZ '2097-04-30 23:59+02',
        TIMESTAMPTZ '2097-05-15 12:00+02', TIMESTAMPTZ '2097-05-25 23:59+02', TIMESTAMPTZ '2097-06-10 12:00+02',
        TIMESTAMPTZ '2097-09-15 23:59+02');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (731, 731, 731, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship, identity_document_type, identity_document_number)
VALUES (731, 'Марија', 'С', 'm73@e.mk', DATE '1997-09-03', 'MK', 'NATIONAL_ID', '7301'),
       (732, 'Никола', 'Т', 'n73@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '7302');
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
VALUES (731, 731, 731, 'T73-001', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00+02', 731),
       (732, 732, 731, 'T73-002', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00+02', 732);
INSERT INTO doctoral_student (id, application_id, matriculation_number, current_semester) VALUES (731, 731, 'M-T73-1', 1), (732, 732, 'M-T73-2', 2);
RESET session_replication_role;

INSERT INTO app_user (id, username, password_hash, full_name, email, role, candidate_id, active) VALUES
    (7301, 'stud73', 'x', 'Марија', 'm73@e.mk', 'CANDIDATE', 731, TRUE),
    (7314, 'nik73',  'x', 'Никола', 'n73@e.mk', 'CANDIDATE', 732, TRUE);
INSERT INTO app_user (id, username, password_hash, full_name, email, role, mentor_id, active) VALUES
    (7302, 'ment73a', 'x', 'Ана',   'a73@e.mk', 'MENTOR', 731, TRUE),
    (7303, 'ment73b', 'x', 'Борис', 'b73@e.mk', 'MENTOR', 732, TRUE),
    (7311, 'ment73c', 'x', 'Вера',  'v73@e.mk', 'MENTOR', 733, TRUE),
    (7313, 'ment73d', 'x', 'Горан', 'g73@e.mk', 'MENTOR', 734, TRUE);
INSERT INTO app_user (id, username, password_hash, full_name, email, role, active) VALUES
    (7304, 'koord73',   'x', 'Координатор',  'k73@e.mk',  'COORDINATOR',    TRUE),
    (7308, 'koord73x',  'x', 'Друг коорд.',  'kx73@e.mk', 'COORDINATOR',    TRUE),
    (7305, 'sovet73',   'x', 'Совет',        's73@e.mk',  'SP_COUNCIL',     TRUE),
    (7306, 'strucen73', 'x', 'Претставник',  'p73@e.mk',  'DOCTORAL_BOARD', TRUE),
    (7307, 'strucen73b','x', 'Друг член',    'p2@e.mk',   'DOCTORAL_BOARD', TRUE);
INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by) VALUES (7304, 731, 'test'), (7308, 732, 'test');

CREATE TEMP VIEW d AS SELECT code, id FROM activity_definition;   -- shared by every programme (V79)

-- An open СЕМ-1 and an open КОНФ-1.
INSERT INTO activity_event (id, definition_id, academic_year, submission_deadline) VALUES
    (7311, (SELECT id FROM d WHERE code = 'СЕМ-1'),  '2098/2099', TIMESTAMPTZ '2098-03-01 23:59+01'),
    (7312, (SELECT id FROM d WHERE code = 'КОНФ-1'), '2098/2099', TIMESTAMPTZ '2098-03-01 23:59+01');
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord73';
SET app.transition_note = '';
UPDATE activity_event SET status = 'OPEN' WHERE id IN (7311, 7312);

-- Marija: a seminar paper and a conference talk; Nikola: the same. Marija's seminar paper
-- stays a draft for a moment.
INSERT INTO activity_submission (id, doctoral_student_id, event_id, title, page_count) VALUES
    (7321, 731, 7311, 'Семинарски труд', 6),
    (7322, 731, 7312, 'Конференциска презентација', NULL),
    (7323, 732, 7312, 'Никола на конференција', NULL),
    (7324, 732, 7311, 'Никола семинар', 7);

\echo ''
\echo '=================== commission_guard_tg: a commission for an accepted submission ==================='
SELECT expect_reject_msg('commission_guard_tg: no commission for a draft submission', 'прифатена пријава',
  $$INSERT INTO commission (id, submission_id) VALUES (7331, 7321)$$);

SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'stud73';
-- V80: before the first conference the student can only share preparation with their mentor.
SELECT expect_constraint('first_conference_semester_tg',
    $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 7322$$);
SELECT expect_constraint('preparation_share_tg',
    $$INSERT INTO preparation_material(student_id,mentor_id,shared_by,file_name,content_type,storage_ref)
      VALUES (731,732,'stud73','test.pdf','application/pdf','test')$$);
SELECT expect_constraint('preparation_format_fk',
    $$INSERT INTO preparation_material(student_id,mentor_id,shared_by,file_name,content_type,storage_ref)
      VALUES (731,731,'stud73','test.txt','text/plain','test')$$);
SELECT expect_accept('preparation_student_fk and preparation_mentor_fk: share with the assigned mentor',
    $$INSERT INTO preparation_material(student_id,mentor_id,shared_by,file_name,content_type,storage_ref)
      VALUES (731,731,'stud73','test.pdf','application/pdf','test')$$);
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord73';
SET app.transition_note = 'Enrolled in semester II';
UPDATE doctoral_student SET current_semester=2 WHERE id=731;
SET app.transition_note = '';
SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'stud73';
SELECT expect_constraint('preparation_share_tg',
    $$INSERT INTO preparation_material(student_id,mentor_id,shared_by,file_name,content_type,storage_ref)
      VALUES (731,731,'stud73','later.pdf','application/pdf','later')$$);
UPDATE activity_submission SET status = 'SUBMITTED' WHERE id IN (7321, 7322);
SET app.actor_user = 'nik73';
UPDATE activity_submission SET status = 'SUBMITTED' WHERE id IN (7323, 7324);
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord73';
UPDATE activity_submission SET status = 'ACCEPTED' WHERE id IN (7321, 7322, 7323, 7324);

SELECT expect_reject_msg('commission_guard_tg: a commission starts as a DRAFT', 'empty DRAFT',
  $$INSERT INTO commission (submission_id, status) VALUES (7321, 'PROPOSED')$$);
SELECT expect_accept('commission_guard_tg: a draft commission for the accepted seminar paper',
  $$INSERT INTO commission (id, submission_id) VALUES (7331, 7321)$$);
SELECT expect_constraint('commission_one_per_submission_uq',
  $$INSERT INTO commission (submission_id) VALUES (7321)$$);

\echo ''
\echo '=================== commission_member_guard_tg: who and how many ==================='
SELECT expect_reject_msg('commission_member_guard_tg: the student is not a member', 'active staff account',
  $$INSERT INTO commission_member (commission_id, app_user_id) VALUES (7331, 7301)$$);
-- V10: SYSTEM_ADMIN and a role-switching account are break-glass/demo accounts, not staff.
INSERT INTO app_user (id, username, password_hash, full_name, email, role, active, can_act_as_any_role) VALUES
    (7309, 'admin73',  'x', 'Администратор', 'adm73@e.mk', 'SYSTEM_ADMIN',   TRUE, FALSE),
    (7310, 'switch73', 'x', 'Демо',          'sw73@e.mk',  'DOCTORAL_BOARD', TRUE, TRUE);
SELECT expect_reject_msg('commission_member_guard_tg: a SYSTEM_ADMIN account is not a member', 'active staff account',
  $$INSERT INTO commission_member (commission_id, app_user_id) VALUES (7331, 7309)$$);
SELECT expect_reject_msg('commission_member_guard_tg: a role-switching account is not a member', 'active staff account',
  $$INSERT INTO commission_member (commission_id, app_user_id) VALUES (7331, 7310)$$);
SELECT expect_accept('commission_member_guard_tg: a member is added',
  $$INSERT INTO commission_member (commission_id, app_user_id) VALUES (7331, 7303)$$);
SELECT expect_constraint('commission_member_uq',
  $$INSERT INTO commission_member (commission_id, app_user_id) VALUES (7331, 7303)$$);
INSERT INTO commission_member (commission_id, app_user_id) VALUES (7331, 7311);

SET app.actor_role = 'MENTOR';
SET app.actor_user = 'ment73a';
SELECT expect_reject_msg('commission_guard_tg: two members are not a commission', 'тричлена',
  $$UPDATE commission SET status = 'PROPOSED' WHERE id = 7331$$);
INSERT INTO commission_member (commission_id, app_user_id) VALUES (7331, 7307);
SELECT expect_reject_msg('commission_member_guard_tg: a fourth member', 'тричлена',
  $$INSERT INTO commission_member (commission_id, app_user_id) VALUES (7331, 7302)$$);
SELECT expect_reject_msg('commission_member_guard_tg: a member is not changed in place', 'not changed',
  $$UPDATE commission_member SET app_user_id = 7302 WHERE commission_id = 7331 AND app_user_id = 7307$$);
SELECT expect_reject_msg('check_commission_composition: a seminar commission without the student''s mentor', 'менторот',
  $$UPDATE commission SET status = 'PROPOSED' WHERE id = 7331$$);
DELETE FROM commission_member WHERE commission_id = 7331 AND app_user_id = 7307;
INSERT INTO commission_member (commission_id, app_user_id) VALUES (7331, 7302);

\echo ''
\echo '=================== commission_guard_tg: a seminar commission is proposed (#9) ==================='
SET app.actor_role = 'SP_COUNCIL';
SET app.actor_user = 'sovet73';
SELECT expect_reject_msg('commission_guard_tg: the council does not approve a draft', 'illegal commission transition',
  $$UPDATE commission SET status = 'APPROVED' WHERE id = 7331$$);
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord73';
SELECT expect_reject_msg('commission_guard_tg: the coordinator does not propose a seminar commission', 'illegal commission transition',
  $$UPDATE commission SET status = 'PROPOSED' WHERE id = 7331$$);
SET app.actor_role = 'MENTOR';
SET app.actor_user = 'ment73b';
SELECT expect_reject_msg('commission_guard_tg: another student''s mentor does not propose it', 'student''s mentor',
  $$UPDATE commission SET status = 'PROPOSED' WHERE id = 7331$$);
SET app.actor_user = 'ment73a';
SELECT expect_accept('commission_guard_tg: the student''s mentor proposes it (diagram A.3)',
  $$UPDATE commission SET status = 'PROPOSED' WHERE id = 7331$$);
SELECT expect_true('commission_guard_tg: the proposal records actor, role and time',
  (SELECT proposed_by = 7302 AND proposed_role = 'MENTOR' AND proposed_at IS NOT NULL AND approved_at IS NULL
     FROM commission WHERE id = 7331));
SELECT expect_true('commission_status_change: the proposal is in the history',
  (SELECT count(*) = 1 FROM commission_status_change
    WHERE commission_id = 7331 AND from_status = 'DRAFT' AND to_status = 'PROPOSED' AND actor_user = 'ment73a'));
SELECT expect_reject_msg('commission_member_guard_tg: no member is added once proposed', 'fixed once',
  $$INSERT INTO commission_member (commission_id, app_user_id) VALUES (7331, 7307)$$);
SELECT expect_reject_msg('commission_member_guard_tg: no member is removed once proposed', 'fixed once',
  $$DELETE FROM commission_member WHERE commission_id = 7331 AND app_user_id = 7311$$);
SELECT expect_reject_msg('commission_guard_tg: the mentor does not approve', 'illegal commission transition',
  $$UPDATE commission SET status = 'APPROVED' WHERE id = 7331$$);
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord73';
SELECT expect_reject_msg('commission_guard_tg: the coordinator does not approve (RC.1)', 'illegal commission transition',
  $$UPDATE commission SET status = 'APPROVED' WHERE id = 7331$$);

SET app.actor_role = 'SP_COUNCIL';
SET app.actor_user = 'sovet73';
SELECT expect_reject_msg('commission_guard_tg: a return needs a reason', 'requires a reason',
  $$UPDATE commission SET status = 'DRAFT' WHERE id = 7331$$);
SET app.transition_note = 'Вториот член не е од потесната научна област.';
SELECT expect_accept('commission_guard_tg: the council returns the proposal with a reason',
  $$UPDATE commission SET status = 'DRAFT' WHERE id = 7331$$);
SET app.transition_note = '';
SELECT expect_true('commission_guard_tg: a returned proposal is cleared and its reason kept',
  (SELECT c.proposed_by IS NULL AND c.proposed_at IS NULL
          AND EXISTS (SELECT 1 FROM commission_status_change h WHERE h.commission_id = c.id
                       AND h.to_status = 'DRAFT' AND h.note LIKE 'Вториот%')
     FROM commission c WHERE c.id = 7331));
SELECT expect_accept('commission_guard_tg: the council proposes it itself',
  $$UPDATE commission SET status = 'PROPOSED' WHERE id = 7331$$);
SELECT expect_reject_msg('commission_guard_tg: the proposal is recorded by the status change only', 'status change only',
  $$UPDATE commission SET proposed_at = now() - interval '1 day' WHERE id = 7331$$);

\echo ''
\echo '=================== commission_approved_review_tg: approval starts the review ==================='
SELECT expect_reject_msg('activity_submission_guard_tg: no review without an approved commission', 'одобри комисијата',
  $$UPDATE activity_submission SET status = 'UNDER_REVIEW' WHERE id = 7324$$);
SELECT expect_accept('commission_guard_tg: the council approves (Art. 42(2))',
  $$UPDATE commission SET status = 'APPROVED' WHERE id = 7331$$);
SELECT expect_true('commission_guard_tg: the approval records actor, role and time',
  (SELECT approved_by = 7305 AND approved_role = 'SP_COUNCIL' AND approved_at IS NOT NULL AND proposed_by = 7305
     FROM commission WHERE id = 7331));
SELECT expect_true('commission_approved_review_tg: the seminar paper is UNDER_REVIEW, in its own history',
  (SELECT s.status = 'UNDER_REVIEW' AND EXISTS (SELECT 1 FROM activity_submission_status_change h
           WHERE h.submission_id = s.id AND h.from_status = 'ACCEPTED' AND h.to_status = 'UNDER_REVIEW'
             AND h.actor_role = 'SP_COUNCIL' AND h.actor_user = 'sovet73')
     FROM activity_submission s WHERE s.id = 7321));
SELECT expect_reject_msg('commission_guard_tg: an approved commission is final', 'illegal commission transition',
  $$UPDATE commission SET status = 'DRAFT' WHERE id = 7331$$);
SELECT expect_reject_msg('commission_guard_tg: an approved commission is not deleted', 'only a draft',
  $$DELETE FROM commission WHERE id = 7331$$);
SELECT expect_reject_msg('commission_guard_tg: a commission keeps its submission', 'keeps its submission',
  $$UPDATE commission SET submission_id = 7324 WHERE id = 7331$$);

\echo ''
\echo '=================== check_commission_composition: a conference commission (Art. 42(4)) ==================='
-- The school names its representative: the event is CLOSED and SCHEDULED.
UPDATE activity_event SET status = 'CLOSED' WHERE id = 7312;
UPDATE activity_event SET held_on = TIMESTAMPTZ '2098-04-01 10:00+02', school_representative_id = 7306,
       status = 'SCHEDULED' WHERE id = 7312;
-- One per candidate: Marija's and Nikola's talks each get their own.
INSERT INTO commission (id, submission_id) VALUES (7332, 7322);
SELECT expect_accept('commission_one_per_submission_uq: another candidate at the same conference has their own',
  $$INSERT INTO commission (id, submission_id) VALUES (7333, 7323)$$);

INSERT INTO commission_member (commission_id, app_user_id) VALUES (7332, 7302), (7332, 7308), (7332, 7306);
SELECT expect_true('commission_composition_issues: an empty conference commission lacks everything',
  (SELECT array_agg(i) = ARRAY['COUNT', 'MENTOR', 'SCHOOL', 'HEAD'] FROM commission_composition_issues(7333) AS i));
SELECT expect_true('commission_composition_issues: a coordinator of another programme is not the раководител',
  (SELECT array_agg(i) = ARRAY['HEAD'] FROM commission_composition_issues(7332) AS i));
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord73';
SELECT expect_reject_msg('check_commission_composition: the coordinator member is of this programme', 'раководителот',
  $$UPDATE commission SET status = 'APPROVED' WHERE id = 7332$$);
DELETE FROM commission_member WHERE commission_id = 7332 AND app_user_id = 7308;
DELETE FROM commission_member WHERE commission_id = 7332 AND app_user_id = 7306;
INSERT INTO commission_member (commission_id, app_user_id) VALUES (7332, 7304), (7332, 7307);
SELECT expect_reject_msg('check_commission_composition: the board member is the event''s school representative', 'претставникот',
  $$UPDATE commission SET status = 'APPROVED' WHERE id = 7332$$);
DELETE FROM commission_member WHERE commission_id = 7332 AND app_user_id = 7307;
INSERT INTO commission_member (commission_id, app_user_id) VALUES (7332, 7306);

SET app.actor_role = 'SP_COUNCIL';
SET app.actor_user = 'sovet73';
SELECT expect_reject_msg('commission_guard_tg: a conference commission is assembled, not proposed to the council', 'illegal commission transition',
  $$UPDATE commission SET status = 'PROPOSED' WHERE id = 7332$$);
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord73x';
SELECT expect_reject_msg('commission_guard_tg: a coordinator of another programme', 'does not act on this programme',
  $$UPDATE commission SET status = 'APPROVED' WHERE id = 7332$$);
SET app.actor_user = 'koord73';
SELECT expect_accept('commission_guard_tg: the coordinator assembles the conference commission',
  $$UPDATE commission SET status = 'APPROVED' WHERE id = 7332$$);
SELECT expect_true('commission_approved_review_tg: a conference talk stays ACCEPTED',
  (SELECT status = 'ACCEPTED' FROM activity_submission WHERE id = 7322));
SELECT expect_true('commission_guard_tg: assembly records the coordinator as proposer and approver',
  (SELECT proposed_by = 7304 AND approved_by = 7304 AND approved_role = 'COORDINATOR' FROM commission WHERE id = 7332));

\echo ''
\echo '=================== activity_submission_guard_tg: member_only edges (A42.3d) ==================='
-- Test-only edges. The conference one is not ACCEPTED → PASSED: V78 seeds that edge and requires
-- the three signatures for it (V78_conference_outcome_tests.sql); the membership rule is the same.
INSERT INTO activity_submission_allowed_transition (from_status, to_status, actor_role, kind, member_only) VALUES
    ('UNDER_REVIEW', 'CHANGES_REQUESTED', 'MENTOR', 'SEMINAR', TRUE),
    ('ACCEPTED', 'WITHDRAWN', 'DOCTORAL_BOARD', 'CONFERENCE', TRUE);
SET app.actor_role = 'MENTOR';
SET app.actor_user = 'ment73d';
SELECT expect_reject_msg('activity_submission_guard_tg: a mentor who is not on the commission', 'approved commission',
  $$UPDATE activity_submission SET status = 'CHANGES_REQUESTED' WHERE id = 7321$$);
SET app.actor_user = 'ment73b';
SELECT expect_accept('activity_submission_guard_tg: any member of the approved commission',
  $$UPDATE activity_submission SET status = 'CHANGES_REQUESTED' WHERE id = 7321$$);

SET app.actor_role = 'DOCTORAL_BOARD';
SET app.actor_user = 'strucen73';
SELECT expect_reject_msg('activity_submission_guard_tg: a member of a commission that is not approved yet', 'approved commission',
  $$UPDATE activity_submission SET status = 'WITHDRAWN' WHERE id = 7323$$);
SET app.actor_user = 'strucen73b';
SELECT expect_reject_msg('activity_submission_guard_tg: a board member who is not on this commission', 'approved commission',
  $$UPDATE activity_submission SET status = 'WITHDRAWN' WHERE id = 7322$$);
SET app.actor_user = 'strucen73';
SELECT expect_accept('activity_submission_guard_tg: the school representative on the approved commission',
  $$UPDATE activity_submission SET status = 'WITHDRAWN' WHERE id = 7322$$);
DELETE FROM activity_submission_allowed_transition
 WHERE member_only AND (from_status, to_status, actor_role) IN
       (('UNDER_REVIEW', 'CHANGES_REQUESTED', 'MENTOR'), ('ACCEPTED', 'WITHDRAWN', 'DOCTORAL_BOARD'));

\echo ''
\echo '=================== constraints ==================='
SELECT expect_accept('commission_guard_tg: a draft commission is deleted, with its members (commission_member_commission_fk)',
  $$INSERT INTO commission_member (commission_id, app_user_id) VALUES (7333, 7303); DELETE FROM commission WHERE id = 7333$$);
SELECT expect_true('commission_member_commission_fk: the members went with it',
  NOT EXISTS (SELECT 1 FROM commission_member WHERE commission_id = 7333));

SELECT expect_constraint('commission_submission_fk',
  $$INSERT INTO commission (submission_id) VALUES (999999)$$);
SELECT expect_constraint('commission_member_user_fk',
  $$ALTER TABLE commission_member DISABLE TRIGGER commission_member_guard_tg;
    INSERT INTO commission_member (commission_id, app_user_id) VALUES (7331, 999999)$$);
SELECT expect_constraint('commission_member_commission_fk',
  $$ALTER TABLE commission_member DISABLE TRIGGER commission_member_guard_tg;
    INSERT INTO commission_member (commission_id, app_user_id) VALUES (999999, 7302)$$);

-- The guard writes these columns itself; with it off, the table's own constraints still hold.
SELECT expect_constraint('commission_status_fk',
  $$ALTER TABLE commission DISABLE TRIGGER commission_guard_tg; INSERT INTO commission (submission_id, status) VALUES (7324, 'LOST')$$);
SELECT expect_constraint('commission_proposed_by_fk',
  $$ALTER TABLE commission DISABLE TRIGGER commission_guard_tg; UPDATE commission SET proposed_by = 999999 WHERE id = 7331$$);
SELECT expect_constraint('commission_proposed_role_fk',
  $$ALTER TABLE commission DISABLE TRIGGER commission_guard_tg; UPDATE commission SET proposed_role = 'NOBODY' WHERE id = 7331$$);
SELECT expect_constraint('commission_approved_by_fk',
  $$ALTER TABLE commission DISABLE TRIGGER commission_guard_tg; UPDATE commission SET approved_by = 999999 WHERE id = 7331$$);
SELECT expect_constraint('commission_approved_role_fk',
  $$ALTER TABLE commission DISABLE TRIGGER commission_guard_tg; UPDATE commission SET approved_role = 'NOBODY' WHERE id = 7331$$);
SELECT expect_constraint('commission_proposal_ck',
  $$ALTER TABLE commission DISABLE TRIGGER commission_guard_tg; UPDATE commission SET proposed_role = NULL WHERE id = 7331$$);
SELECT expect_constraint('commission_approval_ck',
  $$ALTER TABLE commission DISABLE TRIGGER commission_guard_tg; UPDATE commission SET approved_at = NULL WHERE id = 7331$$);

SELECT expect_constraint('commission_status_sort_uq',
  $$INSERT INTO commission_status (code, sort_order) VALUES ('X', 1)$$);
SELECT expect_constraint('commission_transition_from_fk',
  $$INSERT INTO commission_allowed_transition (from_status, to_status, actor_role, kind) VALUES ('X', 'DRAFT', 'DEAN', 'SEMINAR')$$);
SELECT expect_constraint('commission_transition_to_fk',
  $$INSERT INTO commission_allowed_transition (from_status, to_status, actor_role, kind) VALUES ('DRAFT', 'X', 'DEAN', 'SEMINAR')$$);
SELECT expect_constraint('commission_transition_role_fk',
  $$INSERT INTO commission_allowed_transition (from_status, to_status, actor_role, kind) VALUES ('DRAFT', 'PROPOSED', 'NOBODY', 'SEMINAR')$$);
SELECT expect_constraint('commission_transition_kind_ck',
  $$INSERT INTO commission_allowed_transition (from_status, to_status, actor_role, kind) VALUES ('DRAFT', 'PROPOSED', 'DEAN', 'X')$$);
SELECT expect_constraint('commission_transition_no_self_ck',
  $$INSERT INTO commission_allowed_transition (from_status, to_status, actor_role, kind) VALUES ('DRAFT', 'DRAFT', 'DEAN', 'SEMINAR')$$);
SELECT expect_constraint('commission_transition_uq',
  $$INSERT INTO commission_allowed_transition (from_status, to_status, actor_role, kind) VALUES ('DRAFT', 'PROPOSED', 'MENTOR', 'SEMINAR')$$);
SELECT expect_constraint('commission_change_commission_fk',
  $$INSERT INTO commission_status_change (commission_id, from_status, to_status, actor_role, actor_user) VALUES (999999, 'DRAFT', 'PROPOSED', 'MENTOR', 'x')$$);
SELECT expect_constraint('commission_change_from_fk',
  $$INSERT INTO commission_status_change (commission_id, from_status, to_status, actor_role, actor_user) VALUES (7331, 'X', 'PROPOSED', 'MENTOR', 'x')$$);
SELECT expect_constraint('commission_change_to_fk',
  $$INSERT INTO commission_status_change (commission_id, from_status, to_status, actor_role, actor_user) VALUES (7331, 'DRAFT', 'X', 'MENTOR', 'x')$$);
SELECT expect_constraint('commission_change_role_fk',
  $$INSERT INTO commission_status_change (commission_id, from_status, to_status, actor_role, actor_user) VALUES (7331, 'DRAFT', 'PROPOSED', 'NOBODY', 'x')$$);
SELECT expect_constraint('commission_change_no_self_ck',
  $$INSERT INTO commission_status_change (commission_id, from_status, to_status, actor_role, actor_user) VALUES (7331, 'DRAFT', 'DRAFT', 'MENTOR', 'x')$$);
