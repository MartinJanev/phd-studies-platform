-- Tests for V46__appeal_decision_deadline.sql (RC.9). Run by SqlScriptTest on a fresh,
-- fully migrated database.
--
-- Art. 30: the конкурс sets a рок for deciding приговори, after the рок for filing them and no
-- later than the конечна листа.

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

INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on,
                  submission_deadline, preliminary_list_date, appeal_deadline, final_list_date,
                  enrollment_deadline)
VALUES (1, '2098/2099', 'Конкурс', 'Call', 'DRAFT', DATE '2098-10-01',
        TIMESTAMPTZ '2098-04-30 23:59+02', TIMESTAMPTZ '2098-05-15 12:00+02',
        TIMESTAMPTZ '2098-05-25 23:59+02', TIMESTAMPTZ '2098-06-10 12:00+02',
        TIMESTAMPTZ '2098-09-15 23:59+02');

\echo ''
\echo '=================== the рок for deciding приговори (call_appeal_decision_deadline_ck) ==================='
SELECT expect_accept('a конкурс without one is still accepted (created before V46)',
  $$UPDATE call SET appeal_decision_deadline = NULL WHERE id = 1$$);
SELECT expect_reject('deciding cannot be due before filing closes',
  $$UPDATE call SET appeal_decision_deadline = TIMESTAMPTZ '2098-05-20 12:00+02' WHERE id = 1$$);
SELECT expect_reject('nor on the very moment filing closes',
  $$UPDATE call SET appeal_decision_deadline = appeal_deadline WHERE id = 1$$);
SELECT expect_reject('nor after the конечна листа',
  $$UPDATE call SET appeal_decision_deadline = TIMESTAMPTZ '2098-06-11 12:00+02' WHERE id = 1$$);
SELECT expect_accept('between filing and the конечна листа',
  $$UPDATE call SET appeal_decision_deadline = TIMESTAMPTZ '2098-06-05 23:59+02' WHERE id = 1$$);
SELECT expect_accept('on the day of the конечна листа itself',
  $$UPDATE call SET appeal_decision_deadline = final_list_date WHERE id = 1$$);
