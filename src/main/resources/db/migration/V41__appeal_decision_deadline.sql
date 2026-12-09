-- V41__appeal_decision_deadline.sql
--
-- TX.20 (and RC.9 in regulations-audit.md). The рок за одлучување по приговори.
--
-- Art. 30 of the Правилник:
--
--     "Роковите за пријавување на кандидатите, за објавување на листите, ЗА ОДЛУЧУВАЊЕ ПО
--      ПРИГОВОРИ и за другите елементи поврзани со постапката за запишување, се утврдуваат
--      со Конкурсот."
--
-- V1 gave call five рокови and V16 read call.appeal_deadline as the рок for FILING a
-- приговор, concluding "no sixth column is missing". Art. 30 names a sixth: the рок by which
-- the совет DECIDES them. It is listed apart from the рок for publishing the lists, so
-- final_list_date is not that рок — it only bounds it from above, because the конечна листа
-- (Art. 29) is formed after the appeals are decided.
--
-- WHAT THIS ADDS. call.appeal_decision_deadline, between the two it sits between:
--
--     appeal_deadline  <  appeal_decision_deadline  <=  final_list_date
--
-- Strictly after the filing рок, since the совет cannot have decided appeals that may still
-- be filed. On or before the конечна листа: the same day is allowed, a later one is not.
--
-- NULLABLE, on purpose. A NULL means the конкурс names no such рок, and then the only bound
-- is the one there always was, final_list_date — Call.effectiveAppealDecisionDeadline()
-- answers that in Java. Existing конкурси are therefore not backfilled with a date nobody
-- published, and the 26 fixtures that INSERT a конкурс directly keep working. The service
-- writes it for every new конкурс (CallService.createCall requires it, as Art. 30 does).
--
-- NOT A HARD RULE ON THE DECISION. The рок binds the совет, not the candidate: refusing a
-- decision because the совет is late would leave a candidate's приговор undecided forever,
-- which is worse for them than a late answer, and Art. 28(3)'s конечна одлука would never
-- come. So the database states the рок and orders it; the совет's inbox shows how far each
-- приговор is from it, and flags it once it has passed (AppealController). Whether a missed
-- рок should instead block the конечна листа is the professor's to say.
--
-- FROZEN FROM PUBLICATION like the other five: V33's enforce_call_deadlines_draft_only is
-- replaced below with the sixth column added to its comparison, nothing else changed.

ALTER TABLE call
    ADD COLUMN appeal_decision_deadline TIMESTAMPTZ;

COMMENT ON COLUMN call.appeal_decision_deadline IS
    'Art. 30: рок за одлучување по приговори. NULL = none stated; final_list_date then bounds it.';

ALTER TABLE call
    ADD CONSTRAINT call_appeal_decision_deadline_order_ck CHECK (
        appeal_decision_deadline IS NULL
        OR (appeal_deadline < appeal_decision_deadline AND appeal_decision_deadline <= final_list_date)
    );


CREATE OR REPLACE FUNCTION enforce_call_deadlines_draft_only()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF OLD.status = 'DRAFT' THEN
        RETURN NEW;
    END IF;

    IF NEW.submission_deadline      IS DISTINCT FROM OLD.submission_deadline
    OR NEW.preliminary_list_date    IS DISTINCT FROM OLD.preliminary_list_date
    OR NEW.appeal_deadline          IS DISTINCT FROM OLD.appeal_deadline
    OR NEW.appeal_decision_deadline IS DISTINCT FROM OLD.appeal_decision_deadline
    OR NEW.final_list_date          IS DISTINCT FROM OLD.final_list_date
    OR NEW.enrollment_deadline      IS DISTINCT FROM OLD.enrollment_deadline THEN
        RAISE EXCEPTION
            'Art. 20(5)/30: the рокови of a конкурс cannot be changed once it has been published (status %)',
            OLD.status
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$;
