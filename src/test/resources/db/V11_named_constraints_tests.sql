-- H.3b: the constraints of V11__mentor_role.sql, each named by the check that proves it fires.
-- Run by SqlScriptTest on a fresh, fully migrated database.
--
-- A MENTOR account is exactly the one linked to a mentor, and a mentor has at most one account.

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

-- ---------------------------------------------------------------- seed
-- Professor and mentor 901, clear of the catalogue and of any seeded mentor list.
INSERT INTO professor (id, first_name, last_name, email, title)
VALUES (901, 'Ментор', 'Тестовски', 'h3b-mentor@finki.ukim.mk', 'проф. д-р');
INSERT INTO mentor (id, professor_id) VALUES (901, 901);

\echo ''
\echo '=================== app_user.mentor_id ==================='
SELECT expect_rejected_by('a MENTOR account is linked to a mentor',
  'app_user_mentor_link_ck',
  $$INSERT INTO app_user (username, password_hash, full_name, email, role)
    VALUES ('h3b-m', 'x', 'M', 'h3b-m@e.mk', 'MENTOR')$$);
SELECT expect_rejected_by('and only a MENTOR account is',
  'app_user_mentor_link_ck',
  $$INSERT INTO app_user (username, password_hash, full_name, email, role, mentor_id)
    VALUES ('h3b-k', 'x', 'K', 'h3b-k@e.mk', 'COORDINATOR', 901)$$);
SELECT expect_rejected_by('to a mentor who exists',
  'app_user_mentor_fk',
  $$INSERT INTO app_user (username, password_hash, full_name, email, role, mentor_id)
    VALUES ('h3b-m', 'x', 'M', 'h3b-m@e.mk', 'MENTOR', 999999)$$);
SELECT expect_accept('the mentor''s account',
  $$INSERT INTO app_user (username, password_hash, full_name, email, role, mentor_id)
    VALUES ('h3b-m', 'x', 'M', 'h3b-m@e.mk', 'MENTOR', 901)$$);
SELECT expect_rejected_by('a mentor has one account',
  'app_user_mentor_uq',
  $$INSERT INTO app_user (username, password_hash, full_name, email, role, mentor_id)
    VALUES ('h3b-m2', 'x', 'M', 'h3b-m2@e.mk', 'MENTOR', 901)$$);
