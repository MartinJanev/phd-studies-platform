-- H.3b: the trigger of V20__draft_call_deletion.sql, named by the check that proves it fires.
-- Run by SqlScriptTest on a fresh, fully migrated database.
--
-- Art. 20/30: a конкурс that has been published is a public act; only a draft may be deleted.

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
INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date,
                  enrollment_deadline, selection_criteria) VALUES
  (901, '2098/2099', 'Објавен', 'Published', 'PUBLISHED', DATE '2098-03-01', DATE '2098-10-01',
   TIMESTAMPTZ '2098-04-30 23:59+02', TIMESTAMPTZ '2098-05-15 12:00+02',
   TIMESTAMPTZ '2098-05-25 23:59+02', TIMESTAMPTZ '2098-06-10 12:00+02',
   TIMESTAMPTZ '2098-09-15 23:59+02', 'Просек.'),
  (902, '2097/2098', 'Нацрт', 'Draft', 'DRAFT', NULL, DATE '2097-10-01',
   TIMESTAMPTZ '2097-04-30 23:59+02', TIMESTAMPTZ '2097-05-15 12:00+02',
   TIMESTAMPTZ '2097-05-25 23:59+02', TIMESTAMPTZ '2097-06-10 12:00+02',
   TIMESTAMPTZ '2097-09-15 23:59+02', NULL);

\echo ''
\echo '=================== deleting a конкурс ==================='
SELECT expect_rejected_by('a published конкурс is not deleted',
  'call_draft_only_delete_tg',
  $$DELETE FROM call WHERE id = 901$$);
SELECT expect_accept('a draft one may be',
  $$DELETE FROM call WHERE id = 902$$);
