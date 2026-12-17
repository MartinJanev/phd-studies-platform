-- Tests for V59__activity_event_lifecycle.sql (A42.1b). Run by SqlScriptTest on a fresh,
-- fully migrated database. Dates are in 2098 so that "a future deadline" never rots.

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

INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
    (591, 'T59', 'Тест', 'Test', 3, 180),
    (592, 'T59b', 'Друга', 'Other', 3, 180);
INSERT INTO app_user (id, username, password_hash, full_name, email, role, active) VALUES
    (5901, 'koord59',  'x', 'Координатор', 'k59@e.mk', 'COORDINATOR',    TRUE),
    (5902, 'strucen59','x', 'Стручен совет', 's59@e.mk', 'DOCTORAL_BOARD', TRUE),
    (5903, 'other59',  'x', 'Друг',        'o59@e.mk', 'COORDINATOR',    TRUE),
    (5904, 'none59',   'x', 'Без програма', 'n59@e.mk', 'COORDINATOR',   TRUE);
INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by) VALUES
    (5901, 591, 'test'), (5903, 592, 'test');

-- The obligations every programme shares (V79)
CREATE TEMP VIEW d AS SELECT code, id FROM activity_definition;

INSERT INTO activity_event (id, definition_id, academic_year)
VALUES (5911, (SELECT id FROM d WHERE code = 'КОНФ-1'), '2098/2099'),
       (5912, (SELECT id FROM d WHERE code = 'СЕМ-1'),  '2098/2099');

SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord59';

\echo ''
\echo '=================== activity_event_guard_tg: inserts and fixed fields ==================='
SELECT expect_reject('activity_event_guard_tg: an event cannot be inserted already OPEN',
  $$INSERT INTO activity_event (definition_id, academic_year, status, submission_deadline)
    VALUES ((SELECT id FROM d WHERE code = 'КОНФ-1'), '2098/2099', 'OPEN', TIMESTAMPTZ '2098-03-01 23:59+01')$$);
SELECT expect_accept('activity_event_guard_tg: a DRAFT may change its year',
  $$UPDATE activity_event SET academic_year = '2097/2098' WHERE id = 5911$$);
UPDATE activity_event SET academic_year = '2098/2099' WHERE id = 5911;

\echo ''
\echo '=================== activity_event_guard_tg: what each step needs ==================='
SELECT expect_reject('activity_event_guard_tg: OPEN needs a deadline',
  $$UPDATE activity_event SET status = 'OPEN' WHERE id = 5911$$);
SELECT expect_reject('activity_event_guard_tg: OPEN needs a deadline in the future',
  $$UPDATE activity_event SET status = 'OPEN', submission_deadline = TIMESTAMPTZ '2000-01-01 00:00+01' WHERE id = 5911$$);
SELECT expect_reject('activity_event_guard_tg: no skipping DRAFT -> CLOSED',
  $$UPDATE activity_event SET status = 'CLOSED', submission_deadline = TIMESTAMPTZ '2098-03-01 23:59+01' WHERE id = 5911$$);
SELECT expect_accept('activity_event_guard_tg: DRAFT -> OPEN with a deadline',
  $$UPDATE activity_event SET status = 'OPEN', submission_deadline = TIMESTAMPTZ '2098-03-01 23:59+01' WHERE id = 5911$$);
SELECT expect_true('activity_event_status_change: the step is recorded with its actor',
  (SELECT count(*) = 1 FROM activity_event_status_change
    WHERE event_id = 5911 AND from_status = 'DRAFT' AND to_status = 'OPEN'
      AND actor_role = 'COORDINATOR' AND actor_user = 'koord59'));
SELECT expect_reject('activity_event_guard_tg: the activity is fixed once out of DRAFT',
  $$UPDATE activity_event SET definition_id = (SELECT id FROM d WHERE code = 'КОНФ-2') WHERE id = 5911$$);
SELECT expect_reject('activity_event_guard_tg: the year is fixed once out of DRAFT',
  $$UPDATE activity_event SET academic_year = '2097/2098' WHERE id = 5911$$);
SELECT expect_accept('activity_event_guard_tg: OPEN -> CLOSED',
  $$UPDATE activity_event SET status = 'CLOSED' WHERE id = 5911$$);
SELECT expect_reject('activity_event_guard_tg: a conference cannot skip to HELD',
  $$UPDATE activity_event SET status = 'HELD', held_on = TIMESTAMPTZ '2098-04-01 10:00+02' WHERE id = 5911$$);
SELECT expect_reject('activity_event_guard_tg: SCHEDULED needs the школа''s representative',
  $$UPDATE activity_event SET status = 'SCHEDULED', held_on = TIMESTAMPTZ '2098-04-01 10:00+02' WHERE id = 5911$$);
SELECT expect_reject('activity_event_guard_tg: the representative is DOCTORAL_BOARD',
  $$UPDATE activity_event SET school_representative_id = 5903 WHERE id = 5911$$);
SELECT expect_reject('activity_event_representative_fk: an unknown user',
  $$UPDATE activity_event SET school_representative_id = 999999 WHERE id = 5911$$);
SELECT expect_accept('activity_event_guard_tg: CLOSED -> SCHEDULED with date and representative',
  $$UPDATE activity_event SET status = 'SCHEDULED', held_on = TIMESTAMPTZ '2098-04-01 10:00+02',
           school_representative_id = 5902 WHERE id = 5911$$);
SELECT expect_reject('activity_event_guard_tg: PUBLISHED needs the venue (Art. 42(4))',
  $$UPDATE activity_event SET status = 'PUBLISHED' WHERE id = 5911$$);
-- V70, Art. 42(4): never publish late, including by rescheduling a published event.
SELECT expect_reject('activity_event_notice_tg: one second short of the configured notice',
  $$UPDATE activity_event SET status='PUBLISHED', venue='A', held_on=now()+interval '168 hours' - interval '1 second' WHERE id=5911$$);
SELECT expect_accept('activity_event_guard_tg: SCHEDULED -> PUBLISHED with a venue',
  $$UPDATE activity_event SET status = 'PUBLISHED', venue = 'ФИНКИ, амфитеатар' WHERE id = 5911$$);
SELECT expect_accept('activity_event_notice_tg: the exact boundary is allowed',
  $$UPDATE activity_event SET held_on=now()+interval '168 hours' WHERE id=5911$$);
SELECT expect_reject('activity_event_notice_tg: cannot bring a published date too close',
  $$UPDATE activity_event SET held_on=now()+interval '6 days' WHERE id=5911$$);
SELECT expect_reject('activity_event_notice_tg: cannot erase the published date',
  $$UPDATE activity_event SET held_on=NULL WHERE id=5911$$);
SELECT expect_accept('activity_event_guard_tg: PUBLISHED -> HELD',
  $$UPDATE activity_event SET status = 'HELD' WHERE id = 5911$$);
SELECT expect_accept('activity_event_guard_tg: HELD -> ARCHIVED',
  $$UPDATE activity_event SET status = 'ARCHIVED' WHERE id = 5911$$);
SELECT expect_reject('activity_event_guard_tg: ARCHIVED is final',
  $$UPDATE activity_event SET status = 'HELD' WHERE id = 5911$$);

\echo ''
\echo '=================== a seminar may skip SCHEDULED / PUBLISHED ==================='
UPDATE activity_event SET status = 'OPEN', submission_deadline = TIMESTAMPTZ '2098-03-01 23:59+01' WHERE id = 5912;
UPDATE activity_event SET status = 'CLOSED' WHERE id = 5912;
SELECT expect_reject('activity_event_guard_tg: HELD needs a date',
  $$UPDATE activity_event SET status = 'HELD' WHERE id = 5912$$);
SELECT expect_accept('activity_event_guard_tg: a seminar goes CLOSED -> HELD',
  $$UPDATE activity_event SET status = 'HELD', held_on = TIMESTAMPTZ '2098-04-01 10:00+02' WHERE id = 5912$$);

\echo ''
\echo '=================== who may step it ==================='
INSERT INTO activity_event (id, definition_id, academic_year, submission_deadline)
VALUES (5913, (SELECT id FROM d WHERE code = 'КОНФ-2'), '2098/2099', TIMESTAMPTZ '2098-03-01 23:59+01'),
       (5914, (SELECT id FROM d WHERE code = 'КОНФ-2'), '2099/2100', TIMESTAMPTZ '2099-03-01 23:59+01');
SET app.actor_user = 'other59';
SELECT expect_accept('activity_event_guard_tg: a coordinator of any programme, the event being shared (V79)',
  $$UPDATE activity_event SET status = 'OPEN' WHERE id = 5914$$);
SET app.actor_user = 'none59';
SELECT expect_reject('activity_event_guard_tg: a coordinator of no programme (V79, actor_acts_on_any_programme)',
  $$UPDATE activity_event SET status = 'OPEN' WHERE id = 5913$$);
SET app.actor_user = 'nobody59';
SELECT expect_reject('activity_event_guard_tg: a coordinator who is not an account here',
  $$UPDATE activity_event SET status = 'OPEN' WHERE id = 5913$$);
SET app.actor_role = 'CANDIDATE';
SET app.actor_user = 'ana';
SELECT expect_reject('activity_event_guard_tg: a candidate has no edge',
  $$UPDATE activity_event SET status = 'OPEN' WHERE id = 5913$$);
RESET app.actor_role;
RESET app.actor_user;
SELECT expect_reject('activity_event_guard_tg: no actor, no step',
  $$UPDATE activity_event SET status = 'OPEN' WHERE id = 5913$$);

\echo ''
\echo '=================== constraints ==================='
SELECT expect_reject('activity_event_year_ck: a malformed year',
  $$INSERT INTO activity_event (definition_id, academic_year) VALUES ((SELECT id FROM d WHERE code = 'КОНФ-1'), '2098')$$);
SELECT expect_reject('activity_event_definition_fk: an unknown activity',
  $$INSERT INTO activity_event (definition_id, academic_year) VALUES (999999, '2098/2099')$$);
SELECT expect_reject('activity_event_status_fk: an unknown status',
  $$UPDATE activity_event SET status = 'LOST' WHERE id = 5913$$);
SELECT expect_reject('activity_event_status_sort_uq: two statuses in one place',
  $$INSERT INTO activity_event_status (code, sort_order) VALUES ('X', 1)$$);
SELECT expect_reject('activity_event_transition_from_fk: an unknown from-status',
  $$INSERT INTO activity_event_allowed_transition (from_status, to_status, actor_role) VALUES ('X', 'OPEN', 'COORDINATOR')$$);
SELECT expect_reject('activity_event_transition_to_fk: an unknown to-status',
  $$INSERT INTO activity_event_allowed_transition (from_status, to_status, actor_role) VALUES ('DRAFT', 'X', 'COORDINATOR')$$);
SELECT expect_reject('activity_event_transition_role_fk: an unknown role',
  $$INSERT INTO activity_event_allowed_transition (from_status, to_status, actor_role) VALUES ('DRAFT', 'OPEN', 'NOBODY')$$);
SELECT expect_reject('activity_event_transition_kind_ck: an unknown kind',
  $$INSERT INTO activity_event_allowed_transition (from_status, to_status, actor_role, kind) VALUES ('DRAFT', 'OPEN', 'DEAN', 'X')$$);
SELECT expect_reject('activity_event_transition_no_self_ck: a self-loop',
  $$INSERT INTO activity_event_allowed_transition (from_status, to_status, actor_role) VALUES ('OPEN', 'OPEN', 'DEAN')$$);
SELECT expect_reject('activity_event_transition_uq: the same both-kinds edge twice',
  $$INSERT INTO activity_event_allowed_transition (from_status, to_status, actor_role) VALUES ('DRAFT', 'OPEN', 'COORDINATOR')$$);
SELECT expect_reject('activity_event_change_event_fk: history of an unknown event',
  $$INSERT INTO activity_event_status_change (event_id, from_status, to_status, actor_role, actor_user) VALUES (999999, 'DRAFT', 'OPEN', 'COORDINATOR', 'x')$$);
SELECT expect_reject('activity_event_change_from_fk: an unknown from-status',
  $$INSERT INTO activity_event_status_change (event_id, from_status, to_status, actor_role, actor_user) VALUES (5913, 'X', 'OPEN', 'COORDINATOR', 'x')$$);
SELECT expect_reject('activity_event_change_to_fk: an unknown to-status',
  $$INSERT INTO activity_event_status_change (event_id, from_status, to_status, actor_role, actor_user) VALUES (5913, 'DRAFT', 'X', 'COORDINATOR', 'x')$$);
SELECT expect_reject('activity_event_change_role_fk: an unknown role',
  $$INSERT INTO activity_event_status_change (event_id, from_status, to_status, actor_role, actor_user) VALUES (5913, 'DRAFT', 'OPEN', 'NOBODY', 'x')$$);
SELECT expect_reject('activity_event_change_no_self_ck: a change to the same status',
  $$INSERT INTO activity_event_status_change (event_id, from_status, to_status, actor_role, actor_user) VALUES (5913, 'OPEN', 'OPEN', 'COORDINATOR', 'x')$$);
