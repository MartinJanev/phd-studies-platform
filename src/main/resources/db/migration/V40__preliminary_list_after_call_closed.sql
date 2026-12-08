-- V40__preliminary_list_after_call_closed.sql
--
-- RC.6. A прелиминарна листа only once the конкурс is over.
--
-- Art. 26(1): the прелиминарна листа is published „по завршувањето на Конкурсот“. V21 read
-- that as "nobody is still under review", which is half of it. The other half is that nobody
-- can still APPLY: while the конкурс is PUBLISHED or ACTIVE, V1/V27's submission window takes
-- applications until submission_deadline, and one submitted after the листи were formed lands
-- on neither — the same vanishing candidate V19 and V21 were written to prevent, by the
-- other door.
--
-- THE LINE IS THE CALL'S STATUS, not submission_deadline. A конкурс in CLOSED (or ARCHIVED)
-- refuses every submission (V27: only PUBLISHED and ACTIVE accept one), so a list formed
-- then can never miss a candidate. Closing is one explicit, recorded act of the конкурс's
-- lifecycle (V15), which is what „завршување“ describes. Keying on the deadline instead
-- would refuse the same thing while also tying list formation to the wall clock.
-- Whether a конкурс may be CLOSED before its submission_deadline is a separate question,
-- left open (open-regulatory-questions.md #16).
--
-- Replaces V21's function in place: same trigger, same message for the under-review case,
-- one more refusal before it. V19 still owns the FINAL list, which follows these.

CREATE OR REPLACE FUNCTION enforce_preliminary_list_readiness()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_blocking    TEXT;
    v_call_status VARCHAR(16);
BEGIN
    IF NEW.list_type NOT IN ('PRELIMINARY_ADMITTED', 'PRELIMINARY_REJECTED') THEN
        RETURN NEW;
    END IF;

    SELECT c.status
      INTO v_call_status
      FROM call_study_program csp
      JOIN call c ON c.id = csp.call_id
     WHERE csp.id = NEW.call_study_program_id;

    IF v_call_status NOT IN ('CLOSED', 'ARCHIVED') THEN
        RAISE EXCEPTION
            'Art. 26(1): the прелиминарна листа is formed по завршувањето на Конкурсот, and this конкурс is still %',
            v_call_status
            USING ERRCODE = 'check_violation';
    END IF;

    SELECT string_agg(t.status || '=' || t.n, ', ' ORDER BY t.status)
      INTO v_blocking
      FROM (
            SELECT a.status AS status, count(*) AS n
              FROM application a
             WHERE a.call_study_program_id = NEW.call_study_program_id
               AND a.status IN ('SUBMITTED', 'UNDER_ADMINISTRATIVE_REVIEW', 'UNDER_ACADEMIC_REVIEW')
             GROUP BY a.status
           ) t;

    IF v_blocking IS NOT NULL THEN
        RAISE EXCEPTION
            'Art. 26/27: the прелиминарна листа cannot be formed while candidatures are still under review (%)',
            v_blocking
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$;
