-- Constraint tests for V55__notification_outbox.sql (A42.8b). Fresh DB, every migration applied.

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

-- Rejected by the named constraint, not by something else.
CREATE OR REPLACE FUNCTION expect_violates(p_label text, p_constraint text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
DECLARE v_name text;
BEGIN
    BEGIN EXECUTE p_sql; EXCEPTION WHEN others THEN
        GET STACKED DIAGNOSTICS v_name = CONSTRAINT_NAME;
        IF v_name = p_constraint THEN RETURN 'PASS   ' || p_label; END IF;
        RETURN 'FAIL   ' || p_label || '   <-- rejected, but not by ' || p_constraint || ' (' || SQLERRM || ')';
    END;
    RETURN 'FAIL   ' || p_label || '   <-- ACCEPTED but must be REJECTED by ' || p_constraint;
END; $$;

-- ---------------------------------------------------------------- seed
INSERT INTO app_user (id, username, password_hash, full_name, email, role) VALUES
  (1, 'koord', '$2a$10$x', 'Координатор', 'koord@finki.ukim.mk', 'COORDINATOR'),
  (2, 'admin', '$2a$10$x', 'Админ',       'admin@finki.ukim.mk', 'ADMIN_OFFICE');
SELECT setval(pg_get_serial_sequence('app_user', 'id'), 2);

\echo ''
\echo '=================== enqueue (A42.8c) ==================='
SELECT expect_accept('a PENDING row with defaults accepted',
  $$INSERT INTO notification_outbox (id, recipient_user_id, template, params, source_type, source_id)
    VALUES (1, 1, 'event-open', '{"deadline": "2099-05-01"}', 'activity_event', 7)$$);
SELECT expect_accept('a row without a source accepted',
  $$INSERT INTO notification_outbox (id, recipient_user_id, template, locale) VALUES (2, 2, 'submission_returned', 'en')$$);
SELECT setval(pg_get_serial_sequence('notification_outbox', 'id'), 2);
SELECT CASE WHEN status = 'PENDING' AND attempts = 0 AND locale = 'mk' AND recipient_email IS NULL
            THEN 'PASS   defaults: PENDING, 0 attempts, mk, no address yet'
            ELSE 'FAIL   defaults: PENDING, 0 attempts, mk, no address yet' END
  FROM notification_outbox WHERE id = 1;

SELECT expect_violates('a recipient that is no app_user rejected', 'notification_outbox_recipient_fk',
  $$INSERT INTO notification_outbox (recipient_user_id, template) VALUES (99, 'event-open')$$);
SELECT expect_violates('deleting an account that was mailed rejected', 'notification_outbox_recipient_fk',
  $$DELETE FROM app_user WHERE id = 1$$);
SELECT expect_violates('a template with a path in it rejected', 'notification_outbox_template_ck',
  $$INSERT INTO notification_outbox (recipient_user_id, template) VALUES (1, '../secret')$$);
SELECT expect_violates('a template with upper case rejected', 'notification_outbox_template_ck',
  $$INSERT INTO notification_outbox (recipient_user_id, template) VALUES (1, 'EventOpen')$$);
SELECT expect_violates('params that are not a JSON object rejected', 'notification_outbox_params_ck',
  $$INSERT INTO notification_outbox (recipient_user_id, template, params) VALUES (1, 'event-open', '[1, 2]')$$);
SELECT expect_violates('a locale the UI does not have rejected', 'notification_outbox_locale_ck',
  $$INSERT INTO notification_outbox (recipient_user_id, template, locale) VALUES (1, 'event-open', 'de')$$);
SELECT expect_violates('an unknown status rejected', 'notification_outbox_status_ck',
  $$INSERT INTO notification_outbox (recipient_user_id, template, status) VALUES (1, 'event-open', 'QUEUED')$$);
SELECT expect_violates('negative attempts rejected', 'notification_outbox_attempts_ck',
  $$INSERT INTO notification_outbox (recipient_user_id, template, attempts) VALUES (1, 'event-open', -1)$$);
SELECT expect_violates('a source type without an id rejected', 'notification_outbox_source_ck',
  $$INSERT INTO notification_outbox (recipient_user_id, template, source_type) VALUES (1, 'event-open', 'activity_event')$$);
SELECT expect_violates('a source id without a type rejected', 'notification_outbox_source_ck',
  $$INSERT INTO notification_outbox (recipient_user_id, template, source_id) VALUES (1, 'event-open', 7)$$);
SELECT expect_violates('a source type that is not a table name rejected', 'notification_outbox_source_type_ck',
  $$INSERT INTO notification_outbox (recipient_user_id, template, source_type, source_id) VALUES (1, 'event-open', 'Activity Event', 7)$$);

\echo ''
\echo '=================== what each status means ==================='
SELECT expect_violates('SENT without sent_at rejected', 'notification_outbox_status_shape_ck',
  $$UPDATE notification_outbox SET status = 'SENT', recipient_email = 'koord@finki.ukim.mk', attempts = 1 WHERE id = 1$$);
SELECT expect_violates('SENT without an address rejected', 'notification_outbox_status_shape_ck',
  $$UPDATE notification_outbox SET status = 'SENT', sent_at = now(), attempts = 1 WHERE id = 1$$);
SELECT expect_violates('SENT without an attempt rejected', 'notification_outbox_status_shape_ck',
  $$UPDATE notification_outbox SET status = 'SENT', sent_at = now(), recipient_email = 'koord@finki.ukim.mk' WHERE id = 1$$);
SELECT expect_violates('FAILED without a reason rejected', 'notification_outbox_status_shape_ck',
  $$UPDATE notification_outbox SET status = 'FAILED', attempts = 5, last_error = '  ' WHERE id = 1$$);
SELECT expect_violates('NO_ADDRESS with an address rejected', 'notification_outbox_status_shape_ck',
  $$UPDATE notification_outbox SET status = 'NO_ADDRESS', recipient_email = 'koord@finki.ukim.mk' WHERE id = 1$$);
SELECT expect_violates('PENDING with sent_at rejected', 'notification_outbox_status_shape_ck',
  $$UPDATE notification_outbox SET sent_at = now() WHERE id = 1$$);
SELECT expect_violates('a blank address rejected', 'notification_outbox_email_ck',
  $$UPDATE notification_outbox SET recipient_email = ' ' WHERE id = 1$$);

\echo ''
\echo '=================== the dispatcher (A42.8d) ==================='
SELECT expect_accept('a failed attempt leaves it PENDING with the address, error and backoff',
  $$UPDATE notification_outbox SET attempts = 1, recipient_email = 'koord@finki.ukim.mk',
           last_error = '421 try again later', next_attempt_at = now() + interval '1 minute' WHERE id = 1$$);
SELECT expect_accept('then it is SENT',
  $$UPDATE notification_outbox SET status = 'SENT', attempts = 2, sent_at = now() WHERE id = 1$$);
SELECT expect_accept('giving up is FAILED with the reason',
  $$UPDATE notification_outbox SET status = 'FAILED', attempts = 5, recipient_email = 'admin@finki.ukim.mk',
           last_error = '550 mailbox unavailable' WHERE id = 2$$);
SELECT expect_accept('a FAILED row may be queued again',
  $$UPDATE notification_outbox SET status = 'PENDING', next_attempt_at = now() WHERE id = 2$$);
SELECT expect_accept('no usable address is NO_ADDRESS',
  $$UPDATE notification_outbox SET status = 'NO_ADDRESS', recipient_email = NULL WHERE id = 2$$);

\echo ''
\echo '=================== the guard: content fixed, SENT final ==================='
INSERT INTO notification_outbox (id, recipient_user_id, template, params) VALUES (3, 1, 'event-open', '{"a": 1}');
SELECT expect_reject('notification_outbox_guard_tg: changing the recipient rejected',
  $$UPDATE notification_outbox SET recipient_user_id = 2 WHERE id = 3$$);
SELECT expect_reject('notification_outbox_guard_tg: changing the template rejected',
  $$UPDATE notification_outbox SET template = 'other' WHERE id = 3$$);
SELECT expect_reject('notification_outbox_guard_tg: changing the params rejected',
  $$UPDATE notification_outbox SET params = '{"a": 2}' WHERE id = 3$$);
SELECT expect_reject('notification_outbox_guard_tg: changing the locale rejected',
  $$UPDATE notification_outbox SET locale = 'en' WHERE id = 3$$);
SELECT expect_reject('notification_outbox_guard_tg: adding a source afterwards rejected',
  $$UPDATE notification_outbox SET source_type = 'activity_event', source_id = 1 WHERE id = 3$$);
SELECT expect_reject('notification_outbox_guard_tg: any change to a SENT row rejected',
  $$UPDATE notification_outbox SET last_error = 'x' WHERE id = 1$$);
SELECT expect_reject('notification_outbox_guard_tg: a SENT row cannot be re-queued',
  $$UPDATE notification_outbox SET status = 'PENDING', sent_at = NULL WHERE id = 1$$);
SELECT expect_accept('a SENT row may be deleted (retention, E7)',
  $$DELETE FROM notification_outbox WHERE id = 1$$);
