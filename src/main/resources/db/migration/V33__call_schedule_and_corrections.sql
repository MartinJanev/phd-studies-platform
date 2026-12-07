-- V33__call_schedule_and_corrections.sql
--
-- TX.6. Two things about changing a конкурс after it has been created, and where each stops.
--
-- ============================================================================
-- 1. The рокови are frozen at publication
-- ============================================================================
-- All five live on call (V1) and until now were fixed at creation: no screen wrote them
-- again, so a mistyped date on a draft meant deleting the конкурс and starting over. From
-- this migration the service lets them be edited while the конкурс is DRAFT.
--
-- WHY THE LINE IS AT DRAFT — the same line V20 draws for deletion, for the same reason.
-- While a конкурс is a draft nobody has seen it and V1's enforce_submission_window refuses
-- any application against it, so nothing can depend on its dates. From publication they are
-- part of a public act: Art. 20(5) requires „постапките и роковите“ to be IN the конкурс,
-- Art. 30 places every later phase by them, candidates order their affairs by them, and two
-- of them are enforced against the candidate directly (V16 the рок за приговор, V17 the рок
-- за запишување). Moving one afterwards would change the rules under people who already
-- acted on them.
--
-- WHY A TRIGGER AND NOT ONLY THE SERVICE. Until now the rule held because no code wrote the
-- columns. The moment a screen does, "only while DRAFT" is one forgotten check away from
-- being false — so it is stated where every writer has to pass, psql included.
--
-- It compares values (IS DISTINCT FROM) rather than firing on `UPDATE OF`: Hibernate names
-- every column in every UPDATE, so a column-scoped trigger would refuse the lifecycle steps
-- themselves. That is the mistake V27 had to repair elsewhere.
--
-- It judges by OLD.status. The step DRAFT -> PUBLISHED is therefore still allowed to carry
-- changed dates in the same statement — it was a draft when the edit was made.
--
-- This binds SYSTEM_ADMIN too, and there is deliberately no app.admin_override hatch. V10's
-- god mode is over application TRANSITIONS; whether a published конкурс may be amended at
-- all, and what happens to the version candidates applied under, is open question #3
-- („верзионирање на конкурсот“). This migration does not answer it. It only makes sure the
-- answer is not given by accident.
--
-- NOT COVERED, on purpose: teaching_starts_on. It is not one of the five рокови. The service
-- edits it alongside them while DRAFT because a schedule that moves usually moves it too,
-- but freezing it here would be a rule this task was not asked for. Art. 20(4) still holds
-- through call_published_5_months_ck (V1), which is checked on every write.
--
-- call_deadline_order_ck (V1) is untouched and applies to every edit: the five stay in order.

CREATE OR REPLACE FUNCTION enforce_call_deadlines_draft_only()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF OLD.status = 'DRAFT' THEN
        RETURN NEW;
    END IF;

    IF NEW.submission_deadline   IS DISTINCT FROM OLD.submission_deadline
    OR NEW.preliminary_list_date IS DISTINCT FROM OLD.preliminary_list_date
    OR NEW.appeal_deadline       IS DISTINCT FROM OLD.appeal_deadline
    OR NEW.final_list_date       IS DISTINCT FROM OLD.final_list_date
    OR NEW.enrollment_deadline   IS DISTINCT FROM OLD.enrollment_deadline THEN
        RAISE EXCEPTION
            'Art. 20(5)/30: the рокови of a конкурс cannot be changed once it has been published (status %)',
            OLD.status
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER call_deadlines_draft_only_tg
    BEFORE UPDATE ON call
    FOR EACH ROW EXECUTE FUNCTION enforce_call_deadlines_draft_only();


-- ============================================================================
-- 2. call_correction — the record of an administrator correcting a конкурс's text
-- ============================================================================
-- The admin tools could edit an application but not a конкурс, so a typo in its назив,
-- организатор/единица or критериуми за селекција had no fix in the UI once the конкурс left
-- DRAFT (CallService.updateArt20Fields is DRAFT-only, and nothing wrote the назив at all).
-- AdminService.correctCall is that fix, for the SYSTEM_ADMIN account only.
--
-- It is an override, and V10's rule for overrides is that one "is always visible as an
-- override, never invisible". application has application_status_change for that; call has
-- only updated_at, which says a row changed and nothing else. So every field an
-- administrator changes writes one row here: what it said before, what it says now, who
-- changed it, and what state the конкурс was in at the time — the last because correcting a
-- draft and correcting a published конкурс are not the same act.
--
-- WHAT THIS IS NOT. It is not the answer to open question #3. Keeping the superseded text
-- means a published конкурс's earlier wording stays recoverable, which is the least any
-- answer to #3 would need — but whether an amended конкурс is a new *version* that binds
-- the candidates who applied under the old one is still the professor's to settle. Nor is
-- it the конкурс status history TX.11 needs: that records lifecycle steps, this records
-- text.
--
-- Values are TEXT because the widest field (selection_criteria) is. field is the entity's
-- property name, not a FK to anything — five fixed strings written by one method.
--
-- ON DELETE CASCADE follows the конкурс. Only a DRAFT can be deleted (V20), and V20's own
-- reasoning applies: a draft nobody ever saw has no history worth keeping.

CREATE TABLE call_correction (
    id           BIGINT       GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    call_id      BIGINT       NOT NULL,
    field        VARCHAR(32)  NOT NULL,
    old_value    TEXT,
    new_value    TEXT,

    -- The конкурс's status when it was corrected.
    call_status  VARCHAR(16)  NOT NULL,

    -- Plain string, like application_status_change.actor_user — see V9 for why not a FK.
    actor_user   VARCHAR(255) NOT NULL,
    corrected_at TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT call_correction_call_fk
        FOREIGN KEY (call_id) REFERENCES call (id) ON DELETE CASCADE,

    -- A row that changes nothing is noise in an audit trail, and usually a bug in the writer.
    CONSTRAINT call_correction_changed_ck CHECK (old_value IS DISTINCT FROM new_value)
);

CREATE INDEX call_correction_call_ix ON call_correction (call_id);

COMMENT ON TABLE call_correction IS
    'Audit trail of SYSTEM_ADMIN corrections to a конкурс''s text (TX.6): one row per changed field, with the superseded value.';
