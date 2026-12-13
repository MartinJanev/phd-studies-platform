-- Art. 37(3)-(4). Require the changed subjects and their approved request to commit together.
-- The deferred check uses the updated request even after its transaction setting is cleared.
CREATE OR REPLACE FUNCTION enforce_subject_change_request() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'чл. 37: молбата и одлуката се чуваат' USING ERRCODE = 'check_violation';
    END IF;
    IF TG_OP = 'INSERT' THEN
        IF NEW.decision IS NOT NULL OR NEW.applied_at IS NOT NULL THEN
            RAISE EXCEPTION 'a молба is filed undecided' USING ERRCODE = 'check_violation';
        END IF;
        IF NOT EXISTS (SELECT 1 FROM application a WHERE a.id = NEW.application_id AND a.status = 'ENROLLED') THEN
            RAISE EXCEPTION 'чл. 37 ст. 3: молба за промена се поднесува по запишувањето'
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NEW;
    END IF;

    IF ROW(NEW.application_id, NEW.requested_by_role, NEW.requested_by, NEW.rationale, NEW.submitted_at)
       IS DISTINCT FROM
       ROW(OLD.application_id, OLD.requested_by_role, OLD.requested_by, OLD.rationale, OLD.submitted_at) THEN
        RAISE EXCEPTION 'a filed молба is not rewritten' USING ERRCODE = 'check_violation';
    END IF;

    IF OLD.decision IS NOT NULL THEN
        IF OLD.decision <> 'APPROVED' OR OLD.applied_at IS NOT NULL OR NEW.applied_at IS NULL
           OR ROW(NEW.decision, NEW.decision_rationale, NEW.decided_at, NEW.decided_by, NEW.fee_reference)
              IS DISTINCT FROM ROW(OLD.decision, OLD.decision_rationale, OLD.decided_at, OLD.decided_by, OLD.fee_reference)
           OR current_setting('app.subject_change_request_id', true) IS DISTINCT FROM OLD.id::text THEN
            RAISE EXCEPTION 'чл. 37 ст. 4: одлуката на советот е донесена' USING ERRCODE = 'check_violation';
        END IF;
        PERFORM 1 FROM application WHERE id = OLD.application_id FOR NO KEY UPDATE;
        IF NOT EXISTS (
            SELECT 1 FROM application a JOIN app_user u ON u.mentor_id = a.proposed_mentor_id
             WHERE a.id = OLD.application_id AND a.status = 'ENROLLED' AND u.active
               AND lower(u.username) = lower(NEW.applied_by)
        ) THEN
            RAISE EXCEPTION 'only the assigned mentor may apply the decision' USING ERRCODE = 'check_violation';
        END IF;
        IF NOT EXISTS (SELECT 1 FROM subject_change_request_item WHERE request_id = OLD.id) OR EXISTS (
            SELECT 1 FROM subject_change_request_item i WHERE i.request_id = OLD.id
               AND (i.action = 'ADD') IS DISTINCT FROM EXISTS (
                   SELECT 1 FROM student_course_enrolment e
                    WHERE e.application_id = OLD.application_id AND e.course_id = i.course_id
               )
        ) THEN
            RAISE EXCEPTION 'the subject selection must match the approved drops and adds'
                USING ERRCODE = 'check_violation';
        END IF;
        NEW.applied_at := transaction_timestamp();
    ELSE
        IF NEW.applied_at IS NOT NULL THEN
            RAISE EXCEPTION 'a change is carried out after the council approves it' USING ERRCODE = 'check_violation';
        END IF;
        IF NEW.decision IS NOT NULL AND current_setting('app.actor_role', true) IS DISTINCT FROM 'SP_COUNCIL' THEN
            RAISE EXCEPTION 'чл. 37 ст. 4: одлуката ја донесува советот на студиската програма'
                USING ERRCODE = 'check_violation';
        END IF;
    END IF;
    RETURN NEW;
END; $$;

CREATE OR REPLACE FUNCTION enforce_subject_change_selection() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_app BIGINT;
    v_course BIGINT;
    v_moved BOOLEAN;
    v_request TEXT := NULLIF(current_setting('app.subject_change_request_id', true), '');
BEGIN
    IF TG_OP = 'UPDATE' THEN
        v_moved := ROW(NEW.application_id, NEW.course_id, NEW.semester, NEW.academic_year)
            IS DISTINCT FROM ROW(OLD.application_id, OLD.course_id, OLD.semester, OLD.academic_year);
        IF NOT v_moved AND NEW.signed_at IS NOT DISTINCT FROM OLD.signed_at THEN
            RETURN NEW;
        END IF;
        -- Run before the signing rules so the first signature cannot race a direct pick.
        PERFORM 1 FROM application WHERE id IN (OLD.application_id, NEW.application_id)
         ORDER BY id FOR NO KEY UPDATE;
        IF v_moved AND (subject_selection_frozen(OLD.application_id) OR subject_selection_frozen(NEW.application_id)) THEN
            RAISE EXCEPTION 'чл. 37: apply the approved subject change to update the selection'
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NEW;
    END IF;
    v_app := CASE WHEN TG_OP = 'DELETE' THEN OLD.application_id ELSE NEW.application_id END;
    v_course := CASE WHEN TG_OP = 'DELETE' THEN OLD.course_id ELSE NEW.course_id END;
    PERFORM 1 FROM application WHERE id = v_app FOR NO KEY UPDATE;

    IF current_setting('app.admin_override', true) IS DISTINCT FROM 'true'
       AND (v_request IS NOT NULL OR subject_selection_frozen(v_app))
       AND NOT subject_change_allows(v_app, v_course, CASE WHEN TG_OP = 'DELETE' THEN 'DROP' ELSE 'ADD' END) THEN
        RAISE EXCEPTION 'чл. 37: the change must match the approved subjects'
            USING ERRCODE = 'check_violation';
    END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END; $$;

DROP TRIGGER sce_subject_change_selection_tg ON student_course_enrolment;
CREATE TRIGGER sce_change_subject_selection_tg
    BEFORE INSERT OR DELETE OR UPDATE OF application_id, course_id, semester, academic_year, signed_at ON student_course_enrolment
    FOR EACH ROW EXECUTE FUNCTION enforce_subject_change_selection();

-- Any row change made on an approval must finish that same request before commit.
CREATE OR REPLACE FUNCTION enforce_subject_change_completion() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_app BIGINT := CASE WHEN TG_OP = 'DELETE' THEN OLD.application_id ELSE NEW.application_id END;
    v_course BIGINT := CASE WHEN TG_OP = 'DELETE' THEN OLD.course_id ELSE NEW.course_id END;
    v_action TEXT := CASE WHEN TG_OP = 'DELETE' THEN 'DROP' ELSE 'ADD' END;
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM subject_change_request r JOIN subject_change_request_item i ON i.request_id = r.id
         WHERE r.application_id = v_app AND r.applied_at = transaction_timestamp()
           AND i.course_id = v_course AND i.action = v_action
    ) THEN
        RAISE EXCEPTION 'the approved subject change must be carried out together'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END; $$;

DROP TRIGGER sce_subject_change_completion_tg ON student_course_enrolment;
CREATE CONSTRAINT TRIGGER sce_subject_change_completion_tg
    AFTER INSERT OR DELETE ON student_course_enrolment
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    WHEN (NULLIF(current_setting('app.subject_change_request_id', true), '') IS NOT NULL)
    EXECUTE FUNCTION enforce_subject_change_completion();
