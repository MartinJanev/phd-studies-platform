-- Tests for V83__activity_event_deadline_extension.sql. Run by SqlScriptTest on a fresh, fully
-- migrated database. Dates are in 2098 so that "a future deadline" never rots.
--
-- The organiser extends an OPEN event's deadline, only later and into the future; each extension is kept.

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

INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
VALUES (801, 'T80', 'Тест', 'Test', 3, 180);
INSERT INTO app_user (id, username, password_hash, full_name, email, role, active) VALUES
    (8001, 'koord80', 'x', 'Координатор', 'k80@e.mk', 'COORDINATOR', TRUE),
    (8002, 'none80',  'x', 'Без програма', 'n80@e.mk', 'COORDINATOR', TRUE),
    (8003, 'board80', 'x', 'Стручен совет', 'b80@e.mk', 'DOCTORAL_BOARD', TRUE);
INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by) VALUES (8001, 801, 'test');

INSERT INTO activity_event (id, definition_id, academic_year) VALUES
    (8011, (SELECT id FROM activity_definition WHERE code = 'КОНФ-1'), '2098/2099'),
    (8012, (SELECT id FROM activity_definition WHERE code = 'СЕМ-1'),  '2098/2099');

SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord80';
SET app.transition_note = '';

\echo ''
\echo '=================== activity_event_deadline_tg: a DRAFT is not extended, it is announced ==================='
SELECT expect_accept('activity_event_deadline_tg: a draft''s deadline is set freely',
  $$UPDATE activity_event SET submission_deadline = TIMESTAMPTZ '2098-02-01 23:59+01' WHERE id = 8011$$);
SELECT expect_accept('activity_event_deadline_tg: and moved earlier, still a draft',
  $$UPDATE activity_event SET submission_deadline = TIMESTAMPTZ '2098-01-15 23:59+01' WHERE id = 8011$$);
SELECT expect_true('activity_event_deadline_change: a draft''s deadline is no extension',
  NOT EXISTS (SELECT 1 FROM activity_event_deadline_change WHERE event_id = 8011));
UPDATE activity_event SET status = 'OPEN', submission_deadline = TIMESTAMPTZ '2098-03-01 23:59+01' WHERE id = 8011;
SELECT expect_true('activity_event_deadline_change: opening with a deadline is no extension',
  NOT EXISTS (SELECT 1 FROM activity_event_deadline_change WHERE event_id = 8011));

\echo ''
\echo '=================== activity_event_deadline_tg: while OPEN, only later ==================='
SELECT expect_reject('activity_event_deadline_tg: an earlier deadline',
  $$UPDATE activity_event SET submission_deadline = TIMESTAMPTZ '2098-02-01 23:59+01' WHERE id = 8011$$);
SELECT expect_reject('activity_event_deadline_tg: a deadline in the past',
  $$UPDATE activity_event SET submission_deadline = TIMESTAMPTZ '2000-01-01 00:00+01' WHERE id = 8011$$);
SELECT expect_reject('activity_event_deadline_tg: no deadline',
  $$UPDATE activity_event SET submission_deadline = NULL WHERE id = 8011$$);
SET app.actor_role = 'DOCTORAL_BOARD';
SET app.actor_user = 'board80';
SELECT expect_reject('activity_event_deadline_tg: not an organiser',
  $$UPDATE activity_event SET submission_deadline = TIMESTAMPTZ '2098-03-15 23:59+01' WHERE id = 8011$$);
SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'none80';
SELECT expect_reject('activity_event_deadline_tg: a coordinator of no programme',
  $$UPDATE activity_event SET submission_deadline = TIMESTAMPTZ '2098-03-15 23:59+01' WHERE id = 8011$$);
RESET app.actor_role;
RESET app.actor_user;
SELECT expect_reject('activity_event_deadline_tg: no actor',
  $$UPDATE activity_event SET submission_deadline = TIMESTAMPTZ '2098-03-15 23:59+01' WHERE id = 8011$$);

SET app.actor_role = 'COORDINATOR';
SET app.actor_user = 'koord80';
SET app.transition_note = 'Барање од студентите';
SELECT expect_accept('activity_event_deadline_tg: a later deadline, by the organiser',
  $$UPDATE activity_event SET submission_deadline = TIMESTAMPTZ '2098-03-15 23:59+01' WHERE id = 8011$$);
SET app.transition_note = '';
SELECT expect_accept('activity_event_deadline_tg: and again, without a reason',
  $$UPDATE activity_event SET submission_deadline = TIMESTAMPTZ '2098-03-20 23:59+01' WHERE id = 8011$$);
SELECT expect_true('activity_event_deadline_change: each extension is kept, with who and why',
  (SELECT array_agg(to_char(old_deadline AT TIME ZONE 'UTC', 'MM-DD') || '>' || to_char(new_deadline AT TIME ZONE 'UTC', 'MM-DD')
                    || ':' || actor_user || ':' || coalesce(note, '-') ORDER BY id)
     FROM activity_event_deadline_change WHERE event_id = 8011)
  = ARRAY['03-01>03-15:koord80:Барање од студентите', '03-15>03-20:koord80:-']);
SELECT expect_true('activity_event_deadline_tg: the status does not change',
  (SELECT status = 'OPEN' FROM activity_event WHERE id = 8011));
SELECT expect_accept('activity_event_deadline_tg: other edits of an open event are not extensions',
  $$UPDATE activity_event SET venue = 'ФИНКИ' WHERE id = 8011$$);
SELECT expect_true('activity_event_deadline_change: still two',
  (SELECT count(*) = 2 FROM activity_event_deadline_change WHERE event_id = 8011));

\echo ''
\echo '=================== activity_event_deadline_tg: not once CLOSED ==================='
UPDATE activity_event SET status = 'CLOSED' WHERE id = 8011;
SELECT expect_reject('activity_event_deadline_tg: a closed event is not reopened by a later deadline',
  $$UPDATE activity_event SET submission_deadline = TIMESTAMPTZ '2098-04-01 23:59+01' WHERE id = 8011$$);
UPDATE activity_event SET status = 'OPEN', submission_deadline = TIMESTAMPTZ '2098-03-01 23:59+01' WHERE id = 8012;
SELECT expect_reject('activity_event_deadline_tg: nor in the step that closes it',
  $$UPDATE activity_event SET status = 'CLOSED', submission_deadline = TIMESTAMPTZ '2098-04-01 23:59+01' WHERE id = 8012$$);

\echo ''
\echo '=================== activity_event_deadline_change: constraints ==================='
SELECT expect_reject('activity_event_deadline_change_later_ck: an extension that is not later',
  $$INSERT INTO activity_event_deadline_change (event_id, old_deadline, new_deadline, actor_role, actor_user)
    VALUES (8011, TIMESTAMPTZ '2098-03-01 23:59+01', TIMESTAMPTZ '2098-03-01 23:59+01', 'COORDINATOR', 'x')$$);
SELECT expect_reject('activity_event_deadline_change_event_fk: an unknown event',
  $$INSERT INTO activity_event_deadline_change (event_id, old_deadline, new_deadline, actor_role, actor_user)
    VALUES (999999, TIMESTAMPTZ '2098-03-01 23:59+01', TIMESTAMPTZ '2098-03-02 23:59+01', 'COORDINATOR', 'x')$$);
SELECT expect_reject('activity_event_deadline_change_role_fk: an unknown role',
  $$INSERT INTO activity_event_deadline_change (event_id, old_deadline, new_deadline, actor_role, actor_user)
    VALUES (8011, TIMESTAMPTZ '2098-03-01 23:59+01', TIMESTAMPTZ '2098-03-02 23:59+01', 'NOBODY', 'x')$$);
