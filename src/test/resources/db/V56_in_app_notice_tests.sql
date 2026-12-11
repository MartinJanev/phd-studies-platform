-- Constraint tests for V56__in_app_notice.sql (A42.8c). Fresh DB, every migration applied.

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
\echo '=================== writing a notice ==================='
SELECT expect_accept('a notice with a source accepted',
  $$INSERT INTO in_app_notice (id, recipient_user_id, template, params, source_type, source_id)
    VALUES (1, 1, 'event-open', '{"deadline": "2099-05-01"}', 'activity_event', 7)$$);
SELECT expect_accept('a notice without a source accepted',
  $$INSERT INTO in_app_notice (id, recipient_user_id, template) VALUES (2, 2, 'submission_returned')$$);
SELECT setval(pg_get_serial_sequence('in_app_notice', 'id'), 2);

SELECT expect_violates('a recipient that is no app_user rejected', 'in_app_notice_recipient_fk',
  $$INSERT INTO in_app_notice (recipient_user_id, template) VALUES (99, 'event-open')$$);
SELECT expect_violates('a template with a path in it rejected', 'in_app_notice_template_ck',
  $$INSERT INTO in_app_notice (recipient_user_id, template) VALUES (1, '../secret')$$);
SELECT expect_violates('params that are not a JSON object rejected', 'in_app_notice_params_ck',
  $$INSERT INTO in_app_notice (recipient_user_id, template, params) VALUES (1, 'event-open', '"x"')$$);
SELECT expect_violates('a source type without an id rejected', 'in_app_notice_source_ck',
  $$INSERT INTO in_app_notice (recipient_user_id, template, source_type) VALUES (1, 'event-open', 'activity_event')$$);
SELECT expect_violates('a source type that is not a table name rejected', 'in_app_notice_source_type_ck',
  $$INSERT INTO in_app_notice (recipient_user_id, template, source_type, source_id) VALUES (1, 'event-open', 'Event!', 7)$$);
SELECT expect_violates('read before it was written rejected', 'in_app_notice_read_after_created_ck',
  $$UPDATE in_app_notice SET read_at = created_at - interval '1 second' WHERE id = 1$$);

\echo ''
\echo '=================== reading it, and the guard ==================='
SELECT expect_accept('marking it read accepted',
  $$UPDATE in_app_notice SET read_at = now() WHERE id = 1$$);
SELECT expect_reject('in_app_notice_guard_tg: marking it unread again rejected',
  $$UPDATE in_app_notice SET read_at = NULL WHERE id = 1$$);
SELECT expect_reject('in_app_notice_guard_tg: changing the recipient rejected',
  $$UPDATE in_app_notice SET recipient_user_id = 1 WHERE id = 2$$);
SELECT expect_reject('in_app_notice_guard_tg: changing the template rejected',
  $$UPDATE in_app_notice SET template = 'other' WHERE id = 2$$);
SELECT expect_reject('in_app_notice_guard_tg: changing the params rejected',
  $$UPDATE in_app_notice SET params = '{"a": 1}' WHERE id = 2$$);
SELECT expect_reject('in_app_notice_guard_tg: adding a source afterwards rejected',
  $$UPDATE in_app_notice SET source_type = 'activity_event', source_id = 1 WHERE id = 2$$);

\echo ''
\echo '=================== it goes with its account ==================='
SELECT expect_accept('deleting the account deletes its notices',
  $$DELETE FROM app_user WHERE id = 2$$);
SELECT CASE WHEN NOT EXISTS (SELECT 1 FROM in_app_notice WHERE id = 2)
            THEN 'PASS   in_app_notice_recipient_fk cascades the delete'
            ELSE 'FAIL   in_app_notice_recipient_fk cascades the delete' END;
