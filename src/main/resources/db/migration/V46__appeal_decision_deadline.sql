-- V46__appeal_decision_deadline.sql
--
-- RC.9. The конкурс carries a рок for deciding приговори.
--
-- Art. 30 puts on the конкурс „роковите за пријавување …, за објавување на листите, за
-- одлучување по приговори …“. V16 enforces the рок for FILING an appeal (appeal_deadline);
-- the рок for DECIDING one existed nowhere, and V16's header claimed no column was missing.
--
-- THE COLUMN sits between the two dates it is bounded by:
--
--     appeal_deadline < appeal_decision_deadline <= final_list_date
--
-- — appeals are filed, then decided, and the конечна листа comes after the decisions (V19
-- refuses it while one is open). Nullable: конкурси created before this migration have none,
-- and the form requires it for new ones.
--
-- ENFORCED SOFTLY, deliberately. Refusing T13/T14 after the рок would leave an overdue appeal
-- undecidable — the candidate's Art. 28 right would lapse through the совет's delay, not
-- theirs. So the database checks only the order; the совет's inbox flags what is overdue.

ALTER TABLE call
    ADD COLUMN appeal_decision_deadline TIMESTAMPTZ,
    ADD CONSTRAINT call_appeal_decision_deadline_ck CHECK (
        appeal_decision_deadline IS NULL
        OR (appeal_deadline < appeal_decision_deadline AND appeal_decision_deadline <= final_list_date));

COMMENT ON COLUMN call.appeal_decision_deadline IS 'Art. 30: рок за одлучување по приговори';
