-- V19__final_list_readiness.sql
--
-- A конечна листа cannot be established while the programme still holds candidatures
-- without a preliminary outcome — an undecided приговор above all.
--
-- THE GAP THIS CLOSES. FinalListServiceImpl builds the FINAL list from exactly three
-- statuses: PRELIMINARY_ACCEPTED, PRELIMINARY_REJECTED and INELIGIBLE. An application in any
-- other live status matches none of them, so it was simply not on the list — no error, no
-- warning. And because confirmation refuses to run a second time once a FINAL list exists,
-- that omission is permanent: a candidate whose приговор is upheld *after* confirmation can
-- never reach FINAL_ACCEPTED through the application at all.
--
-- THE ORDERING IS THE КОНКУРС'S, NOT A PREFERENCE. Art. 28(1) gives candidates the right to
-- appeal the листа од член 27 став 2. Art. 29(2) has the Стручен совет establish the конечна
-- листа. Art. 30 puts both рокови on the Конкурс:
--
--     "Роковите за пријавување на кандидатите, за објавување на листите, ЗА ОДЛУЧУВАЊЕ ПО
--      ПРИГОВОРИ и за другите елементи поврзани со постапката за запишување, се утврдуваат
--      со Конкурсот."
--
-- and V1's call_deadline_order_ck already encodes the order those рокови must run in:
-- appeal_deadline < final_list_date. So the schema has said since V1 that appeals close
-- before the final list is due; this migration makes the *list* respect what the *deadlines*
-- already declared.
--
-- WHY ON THE LIST INSERT rather than on the FINAL_* transitions. The defect is an omission —
-- a candidate who never gets a transition at all — so guarding the transitions cannot see it.
-- The moment the omission becomes irreversible is the moment the FINAL list row is created,
-- which is also the moment the whole set is known. One guard, at the point of no return.
--
-- WHICH STATUSES BLOCK. Anything live that is not one of the three the list consumes:
-- SUBMITTED, UNDER_ADMINISTRATIVE_REVIEW, UNDER_ACADEMIC_REVIEW, ELIGIBLE, RANKED,
-- APPEAL_SUBMITTED. DRAFT does not block — an unsubmitted application is not a candidature
-- and the candidate may simply never have applied. The terminal statuses (FINAL_REJECTED,
-- ENROLLED, WITHDRAWN) do not block either.
--
-- This binds SYSTEM_ADMIN as well. V10's god mode is over transitions only, and its own
-- header lists the regulatory guards that still apply to it. A programme that genuinely must
-- be finalised early is one whose stragglers are resolved or withdrawn first — which is
-- audited, unlike a silent omission.


CREATE OR REPLACE FUNCTION enforce_final_list_readiness()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_blocking TEXT;
BEGIN
    IF NEW.list_type <> 'FINAL' THEN
        RETURN NEW;
    END IF;

    SELECT string_agg(t.status || '=' || t.n, ', ' ORDER BY t.status)
      INTO v_blocking
      FROM (
            SELECT a.status AS status, count(*) AS n
              FROM application a
             WHERE a.call_study_program_id = NEW.call_study_program_id
               AND a.status IN ('SUBMITTED', 'UNDER_ADMINISTRATIVE_REVIEW',
                                'UNDER_ACADEMIC_REVIEW', 'ELIGIBLE', 'RANKED',
                                'APPEAL_SUBMITTED')
             GROUP BY a.status
           ) t;

    IF v_blocking IS NOT NULL THEN
        RAISE EXCEPTION
            'Art. 28/29: the конечна листа cannot be established while candidatures are unresolved (%)',
            v_blocking
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER admission_list_final_readiness_tg
    BEFORE INSERT ON admission_list
    FOR EACH ROW EXECUTE FUNCTION enforce_final_list_readiness();
