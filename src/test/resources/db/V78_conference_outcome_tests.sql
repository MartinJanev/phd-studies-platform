-- Tests for V78__conference_outcome.sql (A42.5a, with the database side of A42.5b and A42.5d):
-- the conference outcome, the three signatures, the HELD / ARCHIVED gates, one pass per
-- obligation and the retake. Run by SqlScriptTest on a fresh, fully migrated database. Dates are
-- in 2098; the session day is simulated by moving held_on into the past with the triggers off.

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
-- Марија (mentor Ана) and Никола (mentor Борис), enrolled in programme 741, placed with the
-- admission and enrollment gates off. Everything after RESET runs against the real guards.
INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
    (741, 'T74', 'Тест', 'Test', 3, 180);
INSERT INTO professor (id, first_name, last_name, email, title) VALUES
    (741, 'Ана', 'Ментор', 'a74@finki.mk', 'проф. д-р'),
    (742, 'Борис', 'Ментор', 'b74@finki.mk', 'проф. д-р'),
    (743, 'Вера', 'Надвор', 'v74@finki.mk', 'проф. д-р');
INSERT INTO mentor (id, professor_id) VALUES (741, 741), (742, 742), (743, 743);
SET session_replication_role = replica;
INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on, submission_deadline,
                  preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
VALUES (741, '2097/2098', 'Конкурс', 'Call', 'DRAFT', DATE '2097-10-01', TIMESTAMPTZ '2097-04-30 23:59+02',
        TIMESTAMPTZ '2097-05-15 12:00+02', TIMESTAMPTZ '2097-05-25 23:59+02', TIMESTAMPTZ '2097-06-10 12:00+02',
        TIMESTAMPTZ '2097-09-15 23:59+02');
INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                ects_min, ects_min_integrated, gpa_min, english_level_min)
VALUES (741, 741, 741, 10, 60000, 300, 360, 8.00, 'B2');
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship, identity_document_type, identity_document_number)
VALUES (741, 'Марија', 'С', 'm74@e.mk', DATE '1997-09-03', 'MK', 'NATIONAL_ID', '7401'),
       (742, 'Никола', 'Т', 'n74@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '7402');
INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at, proposed_mentor_id)
VALUES (741, 741, 741, 'T74-001', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00+02', 741),
       (742, 742, 741, 'T74-002', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00+02', 742);
INSERT INTO doctoral_student (id, application_id, matriculation_number, current_semester) VALUES (741, 741, 'M-T74-1', 2), (742, 742, 'M-T74-2', 2);
RESET session_replication_role;

INSERT INTO app_user (id, username, password_hash, full_name, email, role, candidate_id, active) VALUES
    (7401, 'stud74', 'x', 'Марија', 'm74@e.mk', 'CANDIDATE', 741, TRUE),
    (7402, 'nik74',  'x', 'Никола', 'n74@e.mk', 'CANDIDATE', 742, TRUE);
INSERT INTO app_user (id, username, password_hash, full_name, email, role, mentor_id, active) VALUES
    (7403, 'ment74a', 'x', 'Ана',   'a74@e.mk', 'MENTOR', 741, TRUE),
    (7404, 'ment74b', 'x', 'Борис', 'b74@e.mk', 'MENTOR', 742, TRUE),
    (7405, 'ment74c', 'x', 'Вера',  'v74@e.mk', 'MENTOR', 743, TRUE);
INSERT INTO app_user (id, username, password_hash, full_name, email, role, active) VALUES
    (7406, 'koord74',   'x', 'Координатор', 'k74@e.mk', 'COORDINATOR',    TRUE),
    (7407, 'strucen74', 'x', 'Претставник', 'p74@e.mk', 'DOCTORAL_BOARD', TRUE);
INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by) VALUES (7406, 741, 'test');

CREATE TEMP VIEW d AS SELECT code, id FROM activity_definition;   -- shared by every programme (V79)

-- An open КОНФ-1 and СЕМ-1; both students apply to КОНФ-1, Марија also to СЕМ-1.
INSERT INTO activity_event (id, definition_id, academic_year, submission_deadline) VALUES
    (7411, (SELECT id FROM d WHERE code = 'КОНФ-1'), '2098/2099', TIMESTAMPTZ '2098-03-01 23:59+01'),
    (7412, (SELECT id FROM d WHERE code = 'СЕМ-1'),  '2098/2099', TIMESTAMPTZ '2098-03-01 23:59+01');
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord74';
SET app.transition_note = '';
UPDATE activity_event SET status = 'OPEN' WHERE id IN (7411, 7412);
INSERT INTO activity_submission (id, doctoral_student_id, event_id, title, page_count) VALUES
    (7421, 741, 7411, 'Марија на конференција', NULL),
    (7422, 742, 7411, 'Никола на конференција', NULL),
    (7423, 741, 7412, 'Марија семинар', 7);
SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'stud74';
UPDATE activity_submission SET status = 'SUBMITTED' WHERE id IN (7421, 7423);
SET app.actor_user = 'nik74';
UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 7422;
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord74';
UPDATE activity_submission SET status = 'ACCEPTED', agenda_position = 1 WHERE id = 7421;
UPDATE activity_submission SET status = 'ACCEPTED', agenda_position = 2 WHERE id = 7422;
UPDATE activity_submission SET status = 'ACCEPTED' WHERE id = 7423;

-- The school names its representative; each candidate's commission is assembled (V77).
UPDATE activity_event SET status = 'CLOSED' WHERE id = 7411;
UPDATE activity_event SET held_on = TIMESTAMPTZ '2098-04-01 10:00+02', venue = 'ФИНКИ, сала 1',
       school_representative_id = 7407, status = 'SCHEDULED' WHERE id = 7411;
INSERT INTO commission (id, submission_id) VALUES (7431, 7421), (7432, 7422);
INSERT INTO commission_member (commission_id, app_user_id) VALUES
    (7431, 7403), (7431, 7406), (7431, 7407),
    (7432, 7404), (7432, 7406), (7432, 7407);
UPDATE commission SET status = 'APPROVED' WHERE id IN (7431, 7432);

\echo ''
\echo '=================== conference_outcome_guard_tg: who and when (diagram A.2) ==================='
SELECT expect_reject_msg('conference_outcome_guard_tg: no outcome before the event is in session', 'откако ќе започне',
  $$INSERT INTO conference_outcome (submission_id, outcome) VALUES (7421, 'PASSED')$$);
UPDATE activity_event SET status = 'PUBLISHED' WHERE id = 7411;
SELECT expect_reject_msg('conference_outcome_guard_tg: published, but its date has not come', 'откако ќе започне',
  $$INSERT INTO conference_outcome (submission_id, outcome) VALUES (7421, 'PASSED')$$);
-- The day of the conference.
SET session_replication_role = replica;
UPDATE activity_event SET held_on = now() - interval '1 hour' WHERE id = 7411;
RESET session_replication_role;

SELECT expect_reject_msg('conference_outcome_guard_tg: only for a conference', 'се води за конференција',
  $$INSERT INTO conference_outcome (submission_id, outcome) VALUES (7423, 'PASSED')$$);
SET app.actor_role = '';
SELECT expect_reject_msg('conference_outcome_guard_tg: the actor is required', 'app.actor_role',
  $$INSERT INTO conference_outcome (submission_id, outcome) VALUES (7421, 'PASSED')$$);
SET app.actor_role = 'MENTOR';
SET app.actor_user = 'ment74c';
SELECT expect_reject_msg('conference_outcome_guard_tg: a mentor who is not on the commission', 'approved commission',
  $$INSERT INTO conference_outcome (submission_id, outcome) VALUES (7421, 'PASSED')$$);
SET app.actor_user = 'ment74b';
SELECT expect_reject_msg('conference_outcome_guard_tg: another candidate''s mentor', 'approved commission',
  $$INSERT INTO conference_outcome (submission_id, outcome) VALUES (7421, 'PASSED')$$);
SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'stud74';
SELECT expect_reject_msg('conference_outcome_guard_tg: not the student', 'approved commission',
  $$INSERT INTO conference_outcome (submission_id, outcome) VALUES (7421, 'PASSED')$$);

-- The edges decide which roles of a member record: remove the mentor's PASSED edge for a moment.
DELETE FROM activity_submission_allowed_transition
 WHERE from_status = 'ACCEPTED' AND to_status = 'PASSED' AND actor_role = 'MENTOR' AND kind = 'CONFERENCE';
SET app.actor_role = 'MENTOR';
SET app.actor_user = 'ment74a';
SELECT expect_reject_msg('conference_outcome_guard_tg: a member whose role has no member_only edge', 'member_only edge',
  $$INSERT INTO conference_outcome (submission_id, outcome) VALUES (7421, 'PASSED')$$);
INSERT INTO activity_submission_allowed_transition (from_status, to_status, actor_role, kind, member_only)
VALUES ('ACCEPTED', 'PASSED', 'MENTOR', 'CONFERENCE', TRUE);

SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord74';
SELECT expect_accept('conference_outcome_guard_tg: the раководител on the commission records ОСВОЕНИ ЕКТС',
  $$INSERT INTO conference_outcome (id, submission_id, outcome, note, recorded_by, recorded_role)
    VALUES (7441, 7421, 'PASSED', '  ', 7401, 'CANDIDATE')$$);
SELECT expect_true('conference_outcome_guard_tg: the guard writes who recorded it, not the caller',
  (SELECT recorded_by = 7406 AND recorded_role = 'COORDINATOR' AND note IS NULL AND version = 1
     FROM conference_outcome WHERE id = 7441));
SELECT expect_reject_msg('conference_outcome_guard_tg: the version is not forged', 'written by the guard',
  $$UPDATE conference_outcome SET version = 9 WHERE id = 7441$$);
SELECT expect_true('conference_outcome_log_tg: RECORDED is in the history',
  (SELECT count(*) = 1 FROM conference_outcome_change
    WHERE outcome_id = 7441 AND action = 'RECORDED' AND outcome = 'PASSED' AND actor_user = 'koord74'));
SELECT expect_constraint('conference_outcome_one_per_submission_uq',
  $$INSERT INTO conference_outcome (submission_id, outcome) VALUES (7421, 'NOT_PASSED')$$);
SELECT expect_reject_msg('conference_outcome_guard_tg: who recorded it is not forged', 'written by the guard',
  $$UPDATE conference_outcome SET recorded_by = 7403 WHERE id = 7441$$);
SELECT expect_reject_msg('conference_outcome_guard_tg: an outcome is never deleted', 'never deleted',
  $$DELETE FROM conference_outcome WHERE id = 7441$$);
SELECT expect_reject_msg('conference_outcome_guard_tg: an outcome keeps its submission', 'keeps its submission',
  $$UPDATE conference_outcome SET submission_id = 7422 WHERE id = 7441$$);

\echo ''
\echo '=================== activity_submission_outcome_tg: PASSED needs the three signatures ==================='
SELECT expect_reject_msg('activity_submission_outcome_tg: a member''s edge alone does not pass the candidate', 'тројца членови',
  $$UPDATE activity_submission SET status = 'PASSED' WHERE id = 7421$$);

\echo ''
\echo '=================== conference_signature_guard_tg: each member, for themselves ==================='
SET app.actor_role = 'MENTOR';
SET app.actor_user = 'ment74a';
SELECT expect_reject_msg('conference_signature_guard_tg: a member signs only for themselves', 'only for themselves',
  $$INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role) VALUES (7441, 7407, 1, 'MENTOR')$$);
SELECT expect_accept('conference_signature_guard_tg: the student''s mentor signs',
  $$INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role, signed_seat, signed_name)
    VALUES (7441, 7403, 1, 'DEAN', 'SCHOOL', 'Forged')$$);
SELECT expect_true('conference_signature_guard_tg: the signature records what was signed, by whom, in which role and seat',
  (SELECT signed_role = 'MENTOR' AND signed_at IS NOT NULL AND signed_outcome = 'PASSED' AND outcome_version = 1
          AND signed_seat = 'MENTOR' AND signed_name = 'Ана'
     FROM conference_outcome_signature WHERE outcome_id = 7441 AND app_user_id = 7403));
SELECT expect_constraint('conference_signature_uq',
  $$INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role) VALUES (7441, 7403, 1, 'MENTOR')$$);
SET app.actor_user = 'ment74b';
SELECT expect_reject_msg('conference_signature_guard_tg: a mentor of another candidate does not sign', 'approved commission',
  $$INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role) VALUES (7441, 7404, 1, 'MENTOR')$$);
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord74';
-- H1: a signature names the version it attests; another version is refused, so a member never
-- signs a record changed after they read it.
SELECT expect_constraint('conference_signature_guard_tg',
  $$INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role) VALUES (7441, 7406, 7, 'COORDINATOR')$$);
SET app.actor_role = 'DOCTORAL_BOARD';
SET app.actor_user = 'strucen74';
SELECT expect_accept('conference_signature_guard_tg: the school''s representative signs',
  $$INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role) VALUES (7441, 7407, 1, 'DOCTORAL_BOARD')$$);
SELECT expect_true('conference_signature_guard_tg: the representative''s seat is SCHOOL',
  (SELECT signed_seat = 'SCHOOL' FROM conference_outcome_signature WHERE outcome_id = 7441 AND app_user_id = 7407));
SELECT expect_reject_msg('conference_signature_guard_tg: a signature is never changed', 'never changed',
  $$UPDATE conference_outcome_signature SET signed_at = now() WHERE outcome_id = 7441$$);
SELECT expect_reject_msg('conference_signature_guard_tg: a signature is not deleted on its own', 'only by changing',
  $$DELETE FROM conference_outcome_signature WHERE outcome_id = 7441$$);
SELECT expect_true('conference_signature_after_tg: two of three signatures leave the candidate ACCEPTED',
  (SELECT status = 'ACCEPTED' FROM activity_submission WHERE id = 7421));

\echo ''
\echo '=================== activity_event_agenda_done_tg: HELD once the agenda is done ==================='
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord74';
SELECT expect_constraint('activity_event_agenda_done_tg',
  $$UPDATE activity_event SET status = 'HELD' WHERE id = 7411$$);

\echo ''
\echo '=================== conference_outcome_guard_tg: a change clears the signatures ==================='
SET app.actor_role = 'MENTOR';
SET app.actor_user = 'ment74a';
SELECT expect_accept('conference_outcome_guard_tg: a member changes the outcome before it is final',
  $$UPDATE conference_outcome SET outcome = 'NOT_PASSED', note = 'Кандидатот не презентираше.' WHERE id = 7441$$);
SELECT expect_true('conference_outcome_guard_tg: the change clears both signatures and records the new actor',
  (SELECT NOT EXISTS (SELECT 1 FROM conference_outcome_signature WHERE outcome_id = 7441)
          AND o.recorded_by = 7403 AND o.recorded_role = 'MENTOR'
     FROM conference_outcome o WHERE o.id = 7441));
SELECT expect_true('conference_outcome_log_tg: CHANGED and two UNSIGNED are in the history',
  (SELECT count(*) FILTER (WHERE action = 'CHANGED' AND outcome = 'NOT_PASSED') = 1
          AND count(*) FILTER (WHERE action = 'UNSIGNED' AND outcome = 'PASSED') = 2
          AND count(*) FILTER (WHERE action = 'SIGNED') = 2
     FROM conference_outcome_change WHERE outcome_id = 7441));
SELECT expect_true('conference_outcome_guard_tg: the change starts version 2',
  (SELECT version = 2 FROM conference_outcome WHERE id = 7441));

\echo ''
\echo '=================== conference_outcome_guard_tg: the note is part of the signed record (L1) ==================='
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord74';
INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role) VALUES (7441, 7406, 2, 'COORDINATOR');
SET app.actor_role = 'MENTOR';
SET app.actor_user = 'ment74a';
SELECT expect_accept('conference_outcome_guard_tg: a member changes only the note',
  $$UPDATE conference_outcome SET note = 'Кандидатот не се појави на конференцијата.' WHERE id = 7441$$);
SELECT expect_true('conference_outcome_guard_tg: a note change clears the signature and starts version 3',
  (SELECT o.version = 3 AND o.outcome = 'NOT_PASSED'
          AND NOT EXISTS (SELECT 1 FROM conference_outcome_signature WHERE outcome_id = 7441)
     FROM conference_outcome o WHERE o.id = 7441));
SELECT expect_true('conference_outcome_log_tg: the note change is CHANGED, with the cleared signature UNSIGNED',
  (SELECT count(*) FILTER (WHERE action = 'CHANGED' AND outcome = 'NOT_PASSED'
                                 AND note = 'Кандидатот не се појави на конференцијата.') = 1
          AND count(*) FILTER (WHERE action = 'UNSIGNED' AND outcome = 'NOT_PASSED' AND signer_user_id = 7406) = 1
     FROM conference_outcome_change WHERE outcome_id = 7441));
SELECT expect_accept('conference_outcome_guard_tg: surrounding spaces in the note are no change',
  $$UPDATE conference_outcome SET note = '  Кандидатот не се појави на конференцијата.  ' WHERE id = 7441$$);
SELECT expect_true('conference_outcome_guard_tg: ... so the version stays 3',
  (SELECT version = 3 FROM conference_outcome WHERE id = 7441));

\echo ''
\echo '=================== conference_event_gate: an accepted candidate is never left out (L5, L6) ==================='
-- Никола is ACCEPTED but, through data written outside the intake, has no agenda position.
UPDATE activity_submission SET agenda_position = NULL WHERE id = 7422;
SELECT expect_true('conference_event_gate: HELD is refused while Никола has no outcome',
  conference_event_gate(7411, 'HELD') = 'activity_event_agenda_done_tg');
SELECT expect_true('conference_event_gate: ARCHIVED is refused while a record is unsigned',
  conference_event_gate(7411, 'ARCHIVED') = 'activity_event_minutes_signed_tg');
SELECT expect_true('conference_event_gate: a seminar event has no such gate',
  conference_event_gate(7412, 'HELD') IS NULL);
-- Никола's talk: the board member records ОСВОЕНИ ЕКТС, position or not.
SET app.actor_role = 'DOCTORAL_BOARD';
SET app.actor_user = 'strucen74';
SELECT expect_accept('conference_outcome_guard_tg: an ACCEPTED candidate without an agenda position is evaluated',
  $$INSERT INTO conference_outcome (id, submission_id, outcome) VALUES (7442, 7422, 'PASSED')$$);
SELECT expect_true('conference_event_gate: HELD is open once every accepted candidate has an outcome',
  conference_event_gate(7411, 'HELD') IS NULL);
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord74';
UPDATE activity_submission SET agenda_position = 2 WHERE id = 7422;

SELECT expect_accept('activity_event_agenda_done_tg: every candidate has an outcome, so the event is HELD',
  $$UPDATE activity_event SET status = 'HELD' WHERE id = 7411$$);
SELECT expect_constraint('activity_event_minutes_signed_tg',
  $$UPDATE activity_event SET status = 'ARCHIVED' WHERE id = 7411$$);

\echo ''
\echo '=================== conference_outcome_guard_tg: once HELD the outcomes are only signed (M3) ==================='
SET app.actor_role = 'DOCTORAL_BOARD';
SET app.actor_user = 'strucen74';
SELECT expect_reject_msg('conference_outcome_guard_tg: no change once the event is HELD', 'откако ќе започне',
  $$UPDATE conference_outcome SET outcome = 'NOT_PASSED' WHERE id = 7442$$);
SELECT expect_reject_msg('conference_outcome_guard_tg: no note change once the event is HELD', 'откако ќе започне',
  $$UPDATE conference_outcome SET note = 'later' WHERE id = 7442$$);
SELECT expect_true('conference_session_open: a HELD event is open for signing only',
  conference_session_open(7411, 'SIGN') AND NOT conference_session_open(7411, 'RECORD'));

\echo ''
\echo '=================== activity_submission_outcome_tg: no withdrawal once recorded ==================='
SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'nik74';
SELECT expect_reject_msg('activity_submission_outcome_tg: the student does not withdraw from a recorded outcome', 'no longer withdrawn',
  $$UPDATE activity_submission SET status = 'WITHDRAWN' WHERE id = 7422$$);

\echo ''
\echo '=================== conference_signature_after_tg: the third signature makes it final ==================='
-- Signing continues on the HELD event.
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord74';
INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role) VALUES (7441, 7406, 3, 'COORDINATOR');
SET app.actor_role = 'MENTOR';
SET app.actor_user = 'ment74a';
INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role) VALUES (7441, 7403, 3, 'MENTOR');
SET app.actor_role = 'DOCTORAL_BOARD';
SET app.actor_user = 'strucen74';
SELECT expect_accept('conference_signature_after_tg: the third member signs on the HELD event',
  $$INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role) VALUES (7441, 7407, 3, 'DOCTORAL_BOARD')$$);
SELECT expect_true('conference_signature_after_tg: Марија is NOT_PASSED, by the last signer, in her history',
  (SELECT s.status = 'NOT_PASSED' AND EXISTS (SELECT 1 FROM activity_submission_status_change h
           WHERE h.submission_id = s.id AND h.from_status = 'ACCEPTED' AND h.to_status = 'NOT_PASSED'
             AND h.actor_role = 'DOCTORAL_BOARD' AND h.actor_user = 'strucen74')
     FROM activity_submission s WHERE s.id = 7421));
SELECT expect_reject_msg('conference_outcome_guard_tg: a final outcome is not changed', 'додека не е конечен',
  $$UPDATE conference_outcome SET outcome = 'PASSED' WHERE id = 7441$$);
SELECT expect_reject_msg('activity_submission_guard_tg: NOT_PASSED is final', 'illegal transition',
  $$UPDATE activity_submission SET status = 'PASSED' WHERE id = 7421$$);

SET app.actor_role = 'MENTOR';
SET app.actor_user = 'ment74b';
INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role) VALUES (7442, 7404, 1, 'MENTOR');
SET app.actor_role = 'DOCTORAL_BOARD';
SET app.actor_user = 'strucen74';
INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role) VALUES (7442, 7407, 1, 'DOCTORAL_BOARD');
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord74';
INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role) VALUES (7442, 7406, 1, 'COORDINATOR');
SELECT expect_true('conference_signature_after_tg: Никола is PASSED',
  (SELECT status = 'PASSED' FROM activity_submission WHERE id = 7422));
SELECT expect_true('activity_submission_outcome_tg: every final submission matches its signed record',
  (SELECT bool_and(o.outcome = s.status
                   AND (SELECT count(*) FROM conference_outcome_signature g
                         WHERE g.outcome_id = o.id AND g.outcome_version = o.version AND g.signed_outcome = o.outcome) = 3)
     FROM activity_submission s JOIN conference_outcome o ON o.submission_id = s.id
    WHERE s.status IN ('PASSED', 'NOT_PASSED')));
SELECT expect_accept('activity_event_minutes_signed_tg: every record is signed, so the event is ARCHIVED',
  $$UPDATE activity_event SET status = 'ARCHIVED' WHERE id = 7411$$);

\echo ''
\echo '=================== conference_outcome_signature: the signed записник keeps its seats (M2) ==================='
-- Later: Марија changes mentor, the event's representative and a member's name change.
SET session_replication_role = replica;
UPDATE application SET proposed_mentor_id = 743 WHERE id = 741;
RESET session_replication_role;
INSERT INTO app_user (id, username, password_hash, full_name, email, role, active) VALUES
    (7408, 'strucen74b', 'x', 'Друг претставник', 'p74b@e.mk', 'DOCTORAL_BOARD', TRUE);
UPDATE activity_event SET school_representative_id = 7408 WHERE id = 7411;
UPDATE app_user SET full_name = 'Ана Преименувана' WHERE id = 7403;
SELECT expect_true('conference_member_seat: the live seats have moved',
  conference_member_seat(7421, 7403) IS NULL AND conference_member_seat(7421, 7407) IS NULL
  AND conference_member_seat(7421, 7406) = 'HEAD');
SELECT expect_true('conference_outcome_signature: the signatures still show the seats and names as signed',
  (SELECT count(*) = 3
          AND count(*) FILTER (WHERE app_user_id = 7403 AND signed_seat = 'MENTOR' AND signed_name = 'Ана' AND signed_role = 'MENTOR') = 1
          AND count(*) FILTER (WHERE app_user_id = 7407 AND signed_seat = 'SCHOOL' AND signed_role = 'DOCTORAL_BOARD') = 1
          AND count(*) FILTER (WHERE app_user_id = 7406 AND signed_seat = 'HEAD' AND signed_role = 'COORDINATOR') = 1
     FROM conference_outcome_signature WHERE outcome_id = 7441));

\echo ''
\echo '=================== A42.5d: the retake, and one pass per obligation ==================='
INSERT INTO activity_event (id, definition_id, academic_year, submission_deadline) VALUES
    (7413, (SELECT id FROM d WHERE code = 'КОНФ-1'), '2098/2099', TIMESTAMPTZ '2098-09-01 23:59+02');
UPDATE activity_event SET status = 'OPEN' WHERE id = 7413;
INSERT INTO activity_submission (id, doctoral_student_id, event_id, title) VALUES
    (7424, 741, 7413, 'Марија, втор обид'),
    (7425, 742, 7413, 'Никола, уште еднаш');
SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'stud74';
SELECT expect_accept('activity_submission_one_obligation_uq: a NOT_PASSED student submits to a later event',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 7424$$);
SELECT expect_true('A42.5d: the earlier attempt keeps its outcome, signatures and history',
  (SELECT s.status = 'NOT_PASSED'
          AND (SELECT count(*) FROM conference_outcome_signature WHERE outcome_id = 7441) = 3
          AND EXISTS (SELECT 1 FROM conference_outcome_change WHERE outcome_id = 7441 AND action = 'CHANGED')
     FROM activity_submission s WHERE s.id = 7421));
SET app.actor_user = 'nik74';
SELECT expect_constraint('activity_submission_one_obligation_uq',
  $$UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = 7425$$);
-- V66's index is the wider rule; with it gone, activity_submission_one_pass_uq still refuses a second pass.
SELECT expect_constraint('activity_submission_one_pass_uq',
  $$DROP INDEX activity_submission_one_obligation_uq;
    SET LOCAL session_replication_role = replica;
    UPDATE activity_submission SET status = 'PASSED' WHERE id = 7425$$);

\echo ''
\echo '=================== constraints ==================='
SELECT expect_constraint('conference_outcome_submission_fk',
  $$ALTER TABLE conference_outcome DISABLE TRIGGER conference_outcome_guard_tg;
    INSERT INTO conference_outcome (submission_id, outcome, recorded_by, recorded_role) VALUES (999999, 'PASSED', 7406, 'COORDINATOR')$$);
SELECT expect_constraint('conference_outcome_outcome_ck',
  $$ALTER TABLE conference_outcome DISABLE TRIGGER conference_outcome_guard_tg;
    INSERT INTO conference_outcome (submission_id, outcome, recorded_by, recorded_role) VALUES (7424, 'REVIEWED', 7406, 'COORDINATOR')$$);
SELECT expect_constraint('conference_outcome_recorded_by_fk',
  $$ALTER TABLE conference_outcome DISABLE TRIGGER conference_outcome_guard_tg;
    INSERT INTO conference_outcome (submission_id, outcome, recorded_by, recorded_role) VALUES (7424, 'PASSED', 999999, 'COORDINATOR')$$);
SELECT expect_constraint('conference_outcome_recorded_role_fk',
  $$ALTER TABLE conference_outcome DISABLE TRIGGER conference_outcome_guard_tg;
    INSERT INTO conference_outcome (submission_id, outcome, recorded_by, recorded_role) VALUES (7424, 'PASSED', 7406, 'NOBODY')$$);
SELECT expect_constraint('conference_signature_outcome_fk',
  $$ALTER TABLE conference_outcome_signature DISABLE TRIGGER conference_signature_guard_tg;
    ALTER TABLE conference_outcome_signature DISABLE TRIGGER conference_signature_after_tg;
    INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_outcome, signed_name, signed_role) VALUES (999999, 7406, 1, 'PASSED', 'x', 'COORDINATOR')$$);
SELECT expect_constraint('conference_signature_user_fk',
  $$ALTER TABLE conference_outcome_signature DISABLE TRIGGER conference_signature_guard_tg;
    ALTER TABLE conference_outcome_signature DISABLE TRIGGER conference_signature_after_tg;
    INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_outcome, signed_name, signed_role) VALUES (7441, 999999, 1, 'PASSED', 'x', 'COORDINATOR')$$);
SELECT expect_constraint('conference_signature_role_fk',
  $$ALTER TABLE conference_outcome_signature DISABLE TRIGGER conference_signature_guard_tg;
    ALTER TABLE conference_outcome_signature DISABLE TRIGGER conference_signature_after_tg;
    INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_outcome, signed_name, signed_role) VALUES (7441, 7405, 1, 'PASSED', 'x', 'NOBODY')$$);
SELECT expect_constraint('conference_change_outcome_fk',
  $$INSERT INTO conference_outcome_change (outcome_id, action, outcome, actor_role, actor_user) VALUES (999999, 'RECORDED', 'PASSED', 'MENTOR', 'x')$$);
SELECT expect_constraint('conference_change_status_fk',
  $$INSERT INTO conference_outcome_change (outcome_id, action, outcome, actor_role, actor_user) VALUES (7441, 'RECORDED', 'LOST', 'MENTOR', 'x')$$);
SELECT expect_constraint('conference_change_signer_fk',
  $$INSERT INTO conference_outcome_change (outcome_id, action, outcome, signer_user_id, actor_role, actor_user) VALUES (7441, 'SIGNED', 'PASSED', 999999, 'MENTOR', 'x')$$);
SELECT expect_constraint('conference_change_role_fk',
  $$INSERT INTO conference_outcome_change (outcome_id, action, outcome, actor_role, actor_user) VALUES (7441, 'RECORDED', 'PASSED', 'NOBODY', 'x')$$);
SELECT expect_constraint('conference_change_action_ck',
  $$INSERT INTO conference_outcome_change (outcome_id, action, outcome, actor_role, actor_user) VALUES (7441, 'ERASED', 'PASSED', 'MENTOR', 'x')$$);
SELECT expect_constraint('conference_change_signer_ck',
  $$INSERT INTO conference_outcome_change (outcome_id, action, outcome, actor_role, actor_user) VALUES (7441, 'SIGNED', 'PASSED', 'MENTOR', 'x')$$);
