-- V21__preliminary_list_readiness.sql
--
-- A прелиминарна листа cannot be formed while candidatures are still under review.
--
-- The same defect V19 closed for the конечна листа, one stage earlier. Art. 26(1) has the
-- единица publish the прелиминарна листа "по завршувањето на Конкурсот" — after the конкурс
-- is done, not while candidatures are still being examined — and Art. 27(1) forms it "врз
-- основа на условите и критериумите", which presupposes every candidature has been measured
-- against them.
--
-- WITHOUT THIS, a candidate still sitting at the administrative or academic gate is simply
-- absent from both lists: the builder reads ELIGIBLE and INELIGIBLE, and anyone earlier
-- matches neither. They are not rejected, not admitted, and not on the посебна листа either —
-- they vanish, and Art. 28's right of appeal attaches to a listа they were never on.
--
-- WHICH STATUSES BLOCK, and why the set differs from V19's. Only the three that precede an
-- eligibility outcome: SUBMITTED, UNDER_ADMINISTRATIVE_REVIEW, UNDER_ACADEMIC_REVIEW.
-- ELIGIBLE and RANKED do NOT block — they are exactly what this list consumes, unlike the
-- конечна листа, which cannot be formed while either is outstanding. DRAFT does not block: an
-- unsubmitted application is not a candidature. Nor do the terminal statuses.
--
-- Fires on the two preliminary list types only; V19 continues to own FINAL.


CREATE OR REPLACE FUNCTION enforce_preliminary_list_readiness()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_blocking TEXT;
BEGIN
    IF NEW.list_type NOT IN ('PRELIMINARY_ADMITTED', 'PRELIMINARY_REJECTED') THEN
        RETURN NEW;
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

CREATE TRIGGER admission_list_preliminary_readiness_tg
    BEFORE INSERT ON admission_list
    FOR EACH ROW EXECUTE FUNCTION enforce_preliminary_list_readiness();
