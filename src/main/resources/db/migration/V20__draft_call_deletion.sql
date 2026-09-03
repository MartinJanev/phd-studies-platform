-- V20__draft_call_deletion.sql
--
-- A конкурс may be deleted only while it is still a DRAFT.
--
-- WHY THE LINE IS AT DRAFT. Up to publication a конкурс is a working document: nobody has
-- seen it, nothing depends on it, and a mistyped academic year is best simply removed. From
-- publication onwards it is a public act. Art. 20(1) has the единица publish it; Art. 30 puts
-- the рокови — за пријавување, за објавување листи, за одлучување по приговори — inside it,
-- and candidates order their affairs by those dates. Deleting one afterwards would erase the
-- instrument the whole procedure hangs from, and every list, приговор and решение that cites
-- it would be left pointing at nothing.
--
-- The schema already says as much elsewhere: call_published_on_required_ck permits a NULL
-- published_on only while status = 'DRAFT'. This is the same boundary, enforced on the way
-- out instead of on the way in.
--
-- THIS ANSWERS A QUESTION V15 LEFT OPEN, AND THE ANSWER IS A CHOICE. V15's header flags it:
-- "abandoning a draft конкурс without publishing it is currently impossible ... If the
-- professor confirms a draft may be discarded, that is one extra pair in the CASE below."
-- It anticipated the fix as a DRAFT -> ARCHIVED lifecycle step. This migration takes the
-- other route — an actual DELETE — because ARCHIVED is a stage of a конкурс that ran, and
-- parking never-published drafts there would put phantom конкурси in every archive listing
-- and in the one-per-academic-year uniqueness. A draft nobody ever saw has no history worth
-- keeping. Both readings are defensible and the Правилник describes neither, so this is
-- recorded as an assumption, not as settled law: see open-regulatory-questions.md #6. The
-- lifecycle CASE in V15 is untouched, so the alternative stays one migration away.
--
-- WHAT ALREADY PROTECTED US, AND WHY IT IS NOT ENOUGH. application.call_study_program_id is
-- ON DELETE RESTRICT, so a конкурс with candidatures cannot be deleted at all — that guard
-- is real and this migration does not duplicate it. But it says nothing about an empty
-- PUBLISHED конкурс, which is exactly the dangerous case: published to the world, applied to
-- by nobody yet, and until now deletable without trace.
--
-- The cascade below it is deliberate and safe: call_study_program goes with the конкурс, and
-- with it the programme's mentors, its required-document list and any admission_list. On a
-- DRAFT none of those can carry a decision, and that is not a hope — V1's
-- enforce_submission_window refuses an application unless the конкурс is PUBLISHED or ACTIVE,
-- so a draft cannot hold a candidature at all. The service still checks for applications
-- before deleting: it is unreachable today, and it is the check that would matter first if a
-- later migration ever allowed the lifecycle to run backwards.
--
-- This binds SYSTEM_ADMIN too. V10's god mode is over TRANSITIONS; its own header lists the
-- regulatory guards that continue to apply, and the integrity of a published конкурс is one.
-- Withdrawing a published конкурс is a change of its status, which is audited, not a DELETE.


CREATE OR REPLACE FUNCTION enforce_draft_only_call_deletion()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF OLD.status <> 'DRAFT' THEN
        RAISE EXCEPTION
            'Art. 20/30: a конкурс that has been published cannot be deleted (status %)', OLD.status
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN OLD;
END;
$$;

CREATE TRIGGER call_draft_only_delete_tg
    BEFORE DELETE ON call
    FOR EACH ROW EXECUTE FUNCTION enforce_draft_only_call_deletion();
