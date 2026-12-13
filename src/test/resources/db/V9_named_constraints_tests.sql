-- H.3b: the constraints and triggers of V9__app_user.sql that no test named yet, each named by
-- the check that proves it fires. Run by SqlScriptTest on a fresh, fully migrated database.
--
-- An account has one role (a real actor_role); a CANDIDATE account is exactly the one linked to
-- a candidate, and a candidate has at most one account.

CREATE OR REPLACE FUNCTION expect_rejected_by(p_label text, p_name text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
DECLARE v_con text; v_ctx text; v_msg text; v_fn text;
BEGIN
    BEGIN EXECUTE p_sql; SET CONSTRAINTS ALL IMMEDIATE;   -- deferred triggers fire here, inside the block
    EXCEPTION WHEN others THEN
        GET STACKED DIAGNOSTICS v_con = CONSTRAINT_NAME, v_ctx = PG_EXCEPTION_CONTEXT, v_msg = MESSAGE_TEXT;
        IF SQLSTATE LIKE '42%' THEN
            RETURN 'FAIL   ' || p_label || '   <-- the test SQL itself is broken (' || v_msg || ')';
        END IF;
        IF v_con = p_name THEN RETURN 'PASS   ' || p_label || '   [' || p_name || ']'; END IF;
        SELECT p.proname INTO v_fn FROM pg_trigger t JOIN pg_proc p ON p.oid = t.tgfoid
         WHERE t.tgname = p_name AND NOT t.tgisinternal LIMIT 1;
        IF v_fn IS NOT NULL AND v_ctx LIKE '%function ' || v_fn || '(%' THEN
            RETURN 'PASS   ' || p_label || '   [' || p_name || ']';
        END IF;
        RETURN 'FAIL   ' || p_label || '   <-- rejected, but not by ' || p_name || ': '
               || COALESCE(NULLIF(v_con, ''), v_msg);
    END;
    RETURN 'FAIL   ' || p_label || '   <-- ACCEPTED but must be REJECTED by ' || p_name;
END; $$;
CREATE OR REPLACE FUNCTION expect_accept(p_label text, p_sql text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
    BEGIN EXECUTE p_sql; SET CONSTRAINTS ALL IMMEDIATE; EXCEPTION WHEN others THEN
        RETURN 'FAIL   ' || p_label || '   <-- REJECTED (' || SQLERRM || ')'; END;
    RETURN 'PASS   ' || p_label;
END; $$;

-- A touch trigger: after p_update, the row p_where of p_table has an updated_at later than the
-- stale value it was given first.
CREATE OR REPLACE FUNCTION expect_touched(p_label text, p_table text, p_where text, p_update text)
RETURNS text LANGUAGE plpgsql AS $$
DECLARE v_after timestamptz;
BEGIN
    EXECUTE format('ALTER TABLE %I DISABLE TRIGGER USER', p_table);
    EXECUTE format('UPDATE %I SET updated_at = TIMESTAMPTZ ''2000-01-01 00:00+00'' WHERE %s', p_table, p_where);
    EXECUTE format('ALTER TABLE %I ENABLE TRIGGER USER', p_table);
    EXECUTE p_update;
    EXECUTE format('SELECT updated_at FROM %I WHERE %s', p_table, p_where) INTO v_after;
    IF v_after > TIMESTAMPTZ '2000-01-01 00:00+00' THEN RETURN 'PASS   ' || p_label; END IF;
    RETURN 'FAIL   ' || p_label || '   <-- updated_at was not moved';
EXCEPTION WHEN others THEN
    RETURN 'FAIL   ' || p_label || '   <-- ' || SQLERRM;
END; $$;

-- ---------------------------------------------------------------- seed
INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                       identity_document_type, identity_document_number)
VALUES (901, 'C901', 'T', 'h3b901@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', 'H3B901');

\echo ''
\echo '=================== app_user ==================='
SELECT expect_rejected_by('the role is an actor_role',
  'app_user_role_fk',
  $$INSERT INTO app_user (username, password_hash, full_name, email, role)
    VALUES ('h3b-x', 'x', 'X', 'h3b-x@e.mk', 'NO_SUCH')$$);
SELECT expect_rejected_by('a CANDIDATE account is linked to a candidate',
  'app_user_candidate_link_ck',
  $$INSERT INTO app_user (username, password_hash, full_name, email, role)
    VALUES ('h3b-c', 'x', 'C', 'h3b-c@e.mk', 'CANDIDATE')$$);
SELECT expect_rejected_by('and only a CANDIDATE account is',
  'app_user_candidate_link_ck',
  $$INSERT INTO app_user (username, password_hash, full_name, email, role, candidate_id)
    VALUES ('h3b-s', 'x', 'S', 'h3b-s@e.mk', 'ADMIN_OFFICE', 901)$$);
SELECT expect_rejected_by('to a candidate who exists',
  'app_user_candidate_fk',
  $$INSERT INTO app_user (username, password_hash, full_name, email, role, candidate_id)
    VALUES ('h3b-c', 'x', 'C', 'h3b-c@e.mk', 'CANDIDATE', 999999)$$);
SELECT expect_accept('the candidate''s account',
  $$INSERT INTO app_user (id, username, password_hash, full_name, email, role, candidate_id)
    VALUES (901, 'h3b-c', 'x', 'C', 'h3b-c@e.mk', 'CANDIDATE', 901)$$);
SELECT expect_rejected_by('a candidate has one account',
  'app_user_candidate_uq',
  $$INSERT INTO app_user (username, password_hash, full_name, email, role, candidate_id)
    VALUES ('h3b-c2', 'x', 'C', 'h3b-c2@e.mk', 'CANDIDATE', 901)$$);
SELECT expect_touched('app_user_touch_tg moves updated_at',
  'app_user', 'id = 901', $$UPDATE app_user SET full_name = 'C.' WHERE id = 901$$);
