-- Art. 37(3)-(4), RC.13b. The mentor carries out the council's exact approved subject change.
-- V63 recorded signature withdrawal as completion. Preserve that historical timestamp,
-- but record completion separately, after the named courses have actually changed.
ALTER TABLE subject_change_request_item RENAME COLUMN carried_out_at TO legacy_released_at;

ALTER TABLE subject_change_request
    ADD COLUMN applied_at TIMESTAMPTZ,
    ADD COLUMN applied_by VARCHAR(255),
    ADD CONSTRAINT subject_change_request_applied_ck CHECK (
        (applied_at IS NULL AND applied_by IS NULL)
        OR (applied_at IS NOT NULL AND decision IS NOT DISTINCT FROM 'APPROVED'
            AND applied_by IS NOT NULL AND btrim(applied_by) <> '')
    );

COMMENT ON COLUMN subject_change_request_item.legacy_released_at IS
    'V63 signature withdrawal time. Does not establish that the approved subject change was carried out.';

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

CREATE OR REPLACE FUNCTION enforce_subject_change_item() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_decision VARCHAR(16);
    v_application BIGINT;
    v_has BOOLEAN;
BEGIN
    SELECT decision, application_id INTO v_decision, v_application FROM subject_change_request
     WHERE id = CASE WHEN TG_OP = 'DELETE' THEN OLD.request_id ELSE NEW.request_id END
       FOR NO KEY UPDATE;

    IF TG_OP = 'DELETE' THEN
        IF v_decision IS NOT NULL THEN
            RAISE EXCEPTION 'a decided молба keeps its subjects' USING ERRCODE = 'check_violation';
        END IF;
        RETURN OLD;
    END IF;

    IF TG_OP = 'UPDATE' THEN
        IF NEW IS DISTINCT FROM OLD THEN
            RAISE EXCEPTION 'an item is not rewritten' USING ERRCODE = 'check_violation';
        END IF;
        RETURN NEW;
    END IF;

    IF v_decision IS NOT NULL OR NEW.legacy_released_at IS NOT NULL THEN
        RAISE EXCEPTION 'a decided молба takes no more subjects' USING ERRCODE = 'check_violation';
    END IF;
    SELECT EXISTS (SELECT 1 FROM student_course_enrolment e
                    WHERE e.application_id = v_application AND e.course_id = NEW.course_id) INTO v_has;
    IF NEW.action = 'DROP' AND NOT v_has THEN
        RAISE EXCEPTION 'only a subject the student has can be dropped' USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.action = 'ADD' AND v_has THEN
        RAISE EXCEPTION 'the student already has this subject' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END; $$;

-- Restore the V44 standalone signature guard. Applying a decision can remove its exact
-- signed rows in one transaction, so there is no separate signature withdrawal.
CREATE OR REPLACE FUNCTION enforce_no_unsign_after_enrollment() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.signed_at IS NOT NULL AND NEW.signed_at IS NULL
       AND current_setting('app.admin_override', true) IS DISTINCT FROM 'true'
       AND EXISTS (SELECT 1 FROM application WHERE id = NEW.application_id AND status = 'ENROLLED') THEN
        RAISE EXCEPTION
            'чл. 37 ст. 3-4: по запишувањето избраните предмети се менуваат само по молба и одлука на советот'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END; $$;

CREATE FUNCTION subject_selection_frozen(p_application_id BIGINT) RETURNS BOOLEAN
LANGUAGE sql STABLE AS $$
    SELECT EXISTS (SELECT 1 FROM application a WHERE a.id = p_application_id AND a.status = 'ENROLLED')
       AND (
           EXISTS (SELECT 1 FROM student_course_enrolment e
                    WHERE e.application_id = p_application_id AND e.signed_at IS NOT NULL)
           OR EXISTS (
               SELECT 1 FROM subject_change_request r JOIN subject_change_request_item i ON i.request_id = r.id
                WHERE r.application_id = p_application_id
                  AND (r.applied_at IS NOT NULL OR i.legacy_released_at IS NOT NULL)
           )
       );
$$;

CREATE FUNCTION subject_change_allows(p_application_id BIGINT, p_course_id BIGINT, p_action TEXT)
RETURNS BOOLEAN LANGUAGE sql STABLE AS $$
    SELECT EXISTS (
        SELECT 1 FROM subject_change_request r JOIN subject_change_request_item i ON i.request_id = r.id
          JOIN application a ON a.id = r.application_id
         WHERE r.id::text = current_setting('app.subject_change_request_id', true)
           AND r.application_id = p_application_id AND r.decision = 'APPROVED' AND r.applied_at IS NULL
           AND a.status = 'ENROLLED' AND i.course_id = p_course_id AND i.action = p_action
    );
$$;

CREATE OR REPLACE FUNCTION sce_signed_not_deletable() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.signed_at IS NOT NULL AND NOT subject_change_allows(OLD.application_id, OLD.course_id, 'DROP') THEN
        RAISE EXCEPTION 'a signed subject cannot be removed; withdraw the signature first'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN OLD;
END; $$;

CREATE FUNCTION enforce_subject_change_selection() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_app BIGINT;
    v_course BIGINT;
    v_request TEXT := NULLIF(current_setting('app.subject_change_request_id', true), '');
BEGIN
    IF TG_OP = 'UPDATE' THEN
        IF ROW(NEW.application_id, NEW.course_id, NEW.semester, NEW.academic_year)
           IS DISTINCT FROM ROW(OLD.application_id, OLD.course_id, OLD.semester, OLD.academic_year)
           AND (subject_selection_frozen(OLD.application_id) OR subject_selection_frozen(NEW.application_id)) THEN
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

CREATE TRIGGER sce_subject_change_selection_tg
    BEFORE INSERT OR DELETE OR UPDATE OF application_id, course_id, semester, academic_year ON student_course_enrolment
    FOR EACH ROW EXECUTE FUNCTION enforce_subject_change_selection();

-- Any row change made on an approval must finish that same request before commit.
CREATE FUNCTION enforce_subject_change_completion() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_app BIGINT := CASE WHEN TG_OP = 'DELETE' THEN OLD.application_id ELSE NEW.application_id END;
BEGIN
    IF EXISTS (
        SELECT 1 FROM subject_change_request r
         WHERE r.id::text = current_setting('app.subject_change_request_id', true)
           AND r.application_id = v_app AND r.applied_at IS NULL
    ) THEN
        RAISE EXCEPTION 'the approved subject change must be carried out together'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END; $$;

CREATE CONSTRAINT TRIGGER sce_subject_change_completion_tg
    AFTER INSERT OR DELETE ON student_course_enrolment
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION enforce_subject_change_completion();
