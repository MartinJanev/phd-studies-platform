-- V79__shared_activity_definitions.sql
--
-- Seminars and annual conferences are shared by every doctoral study programme: there is one
-- СЕМ-1, not an INF СЕМ-1 and a KNI СЕМ-1. Students of every programme apply to the same event,
-- and it is organised once.
--
-- Until now V58 gave every programme its own five Art. 42 obligations
-- (study_program_activity_defaults_tg), so a coordinator created one КОНФ-1 per programme. This
-- migration keeps five obligations in all:
--
--   * the copies of one obligation (same code) are merged into the oldest, and every event (and,
--     through V66's ON UPDATE CASCADE, every submission) is moved to it. Existing events are kept
--     as they are: two events that were held separately stay two events;
--   * activity_definition loses study_program_id, and a new programme no longer gets its own copy;
--   * a fresh database, where no programme existed yet, gets the five defaults here.
--
-- Who acts on what, now that an event has no programme:
--   * an event is organised by any organiser (COORDINATOR, SP_COUNCIL; V59's edges). A programme-
--     scoped role (V36) needs at least one programme, so an unassigned coordinator still cannot;
--   * a submission, its commission and its commission's „раководител“ seat follow the STUDENT's
--     programme: a coordinator of KNI accepts or returns KNI students' applications to the shared
--     event, and the head on a KNI student's conference commission is a coordinator of KNI.


-- ---- 1. the prerequisite is an earlier obligation (no programme to match any more) ----------

CREATE OR REPLACE FUNCTION enforce_activity_prerequisite() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_ok BOOLEAN;
BEGIN
    IF NEW.prerequisite_definition_id IS NULL THEN RETURN NEW; END IF;
    IF TG_OP = 'UPDATE'
       AND NEW.prerequisite_definition_id IS NOT DISTINCT FROM OLD.prerequisite_definition_id
       AND NEW.semester = OLD.semester THEN
        RETURN NEW;
    END IF;
    SELECT p.semester < NEW.semester INTO v_ok
      FROM activity_definition p WHERE p.id = NEW.prerequisite_definition_id;
    IF NOT v_ok THEN
        RAISE EXCEPTION 'чл. 42 ст. 4: предусловот е претходна активност'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END; $$;


-- ---- 2. merge the per-programme copies -------------------------------------------------------

CREATE TEMP TABLE activity_definition_merge ON COMMIT DROP AS
SELECT d.id AS old_id, c.id AS new_id
  FROM activity_definition d
  JOIN (SELECT code, min(id) AS id FROM activity_definition GROUP BY code) c ON c.code = d.code;

-- Moving a non-DRAFT event to another definition is refused by its guards (V59, V70), and the
-- cascade to activity_submission.definition_id fires the submission's. The move changes only
-- which row of the same obligation the event points to, so the guards are off for it.
ALTER TABLE activity_event DISABLE TRIGGER USER;
ALTER TABLE activity_submission DISABLE TRIGGER USER;

UPDATE activity_event e
   SET definition_id = m.new_id
  FROM activity_definition_merge m
 WHERE m.old_id = e.definition_id AND m.new_id <> m.old_id;

ALTER TABLE activity_event ENABLE TRIGGER USER;
ALTER TABLE activity_submission ENABLE TRIGGER USER;

UPDATE activity_definition d
   SET prerequisite_definition_id = m.new_id
  FROM activity_definition_merge m
 WHERE m.old_id = d.prerequisite_definition_id AND m.new_id <> m.old_id
   AND d.id IN (SELECT new_id FROM activity_definition_merge);

DELETE FROM activity_definition d
 WHERE EXISTS (SELECT 1 FROM activity_definition_merge m WHERE m.old_id = d.id AND m.new_id <> m.old_id);


-- ---- 3. no programme on an obligation --------------------------------------------------------

DROP TRIGGER study_program_activity_defaults_tg ON study_program;
DROP FUNCTION study_program_activity_defaults();
DROP FUNCTION seed_activity_definitions(BIGINT);

ALTER TABLE activity_definition
    DROP CONSTRAINT activity_definition_ordinal_uq,
    DROP CONSTRAINT activity_definition_code_uq,
    DROP CONSTRAINT activity_definition_semester_uq,
    DROP CONSTRAINT activity_definition_program_fk,
    DROP COLUMN study_program_id,
    ADD CONSTRAINT activity_definition_ordinal_uq  UNIQUE (kind, ordinal),
    ADD CONSTRAINT activity_definition_code_uq     UNIQUE (code),
    ADD CONSTRAINT activity_definition_semester_uq UNIQUE (semester);

COMMENT ON TABLE activity_definition IS
    'Art. 42: one obligation (семинар or годишна конференција), shared by every programme. Five in all, 18 ЕКТС (42(1)).';
COMMENT ON COLUMN activity_definition.prerequisite_definition_id IS
    'Art. 42(4): КОНФ-2 / КОНФ-3 present the reviewed paper of the seminar before them.';

-- The Art. 42 defaults (V58), where there were no programmes to have copied them from.
DO $$
DECLARE
    v_sem1 BIGINT;
    v_sem2 BIGINT;
BEGIN
    IF EXISTS (SELECT 1 FROM activity_definition) THEN RETURN; END IF;
    INSERT INTO activity_definition (kind, ordinal, code, semester, ects, notice_days_min, presentation_minutes)
    VALUES ('CONFERENCE', 1, 'КОНФ-1', 2, 4, 7, 10);
    INSERT INTO activity_definition (kind, ordinal, code, semester, ects, min_pages)
    VALUES ('SEMINAR', 1, 'СЕМ-1', 3, 3, 5) RETURNING id INTO v_sem1;
    INSERT INTO activity_definition (kind, ordinal, code, semester, ects, notice_days_min, presentation_minutes, prerequisite_definition_id)
    VALUES ('CONFERENCE', 2, 'КОНФ-2', 4, 4, 7, 10, v_sem1);
    INSERT INTO activity_definition (kind, ordinal, code, semester, ects, min_pages)
    VALUES ('SEMINAR', 2, 'СЕМ-2', 5, 3, 10) RETURNING id INTO v_sem2;
    INSERT INTO activity_definition (kind, ordinal, code, semester, ects, notice_days_min, presentation_minutes, prerequisite_definition_id)
    VALUES ('CONFERENCE', 3, 'КОНФ-3', 6, 4, 7, 10, v_sem2);
END $$;


-- ---- 4. who acts --------------------------------------------------------------------------

-- The programme a doctoral student studies on.
CREATE FUNCTION doctoral_student_programme(p_doctoral_student_id BIGINT) RETURNS BIGINT
LANGUAGE sql STABLE AS $$
    SELECT csp.study_program_id
      FROM doctoral_student ds
      JOIN application a ON a.id = ds.application_id
      JOIN call_study_program csp ON csp.id = a.call_study_program_id
     WHERE ds.id = p_doctoral_student_id;
$$;

-- May this account, acting under this role, act on some programme? The question V36 asks of
-- one programme, asked of a shared event: a role that is not programme-scoped may; a scoped one
-- needs an account here with at least one programme (or the role-switching demo account, V10).
CREATE FUNCTION actor_acts_on_any_programme(p_role TEXT, p_username TEXT) RETURNS BOOLEAN
LANGUAGE plpgsql STABLE AS $$
DECLARE
    v_user_id BIGINT;
    v_any     BOOLEAN;
BEGIN
    IF NOT COALESCE((SELECT r.programme_scoped FROM actor_role r WHERE r.code = p_role), FALSE) THEN
        RETURN TRUE;
    END IF;
    SELECT u.id, u.can_act_as_any_role INTO v_user_id, v_any
      FROM app_user u WHERE lower(u.username) = lower(p_username);
    IF NOT FOUND THEN
        RETURN FALSE;
    END IF;
    RETURN v_any OR EXISTS (SELECT 1 FROM app_user_study_program a WHERE a.app_user_id = v_user_id);
END; $$;


-- V59's event guard: the organiser no longer needs the event's programme, only some programme.
CREATE OR REPLACE FUNCTION enforce_activity_event() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_role    TEXT := current_setting('app.actor_role', true);
    v_user    TEXT := current_setting('app.actor_user', true);
    v_note    TEXT := NULLIF(current_setting('app.transition_note', true), '');
    v_kind    TEXT;
    v_requires_reason BOOLEAN;
BEGIN
    IF NEW.school_representative_id IS NOT NULL
       AND (TG_OP = 'INSERT' OR NEW.school_representative_id IS DISTINCT FROM OLD.school_representative_id)
       AND NOT EXISTS (SELECT 1 FROM app_user u WHERE u.id = NEW.school_representative_id AND u.role = 'DOCTORAL_BOARD') THEN
        RAISE EXCEPTION 'дијаграм А.1: претставникот на школата е член на Стручниот совет (DOCTORAL_BOARD)'
            USING ERRCODE = 'check_violation';
    END IF;

    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'DRAFT' THEN
            RAISE EXCEPTION 'an activity event starts as DRAFT' USING ERRCODE = 'check_violation';
        END IF;
        RETURN NEW;
    END IF;

    IF NEW.status IS NOT DISTINCT FROM OLD.status THEN
        IF OLD.status <> 'DRAFT'
           AND (NEW.definition_id <> OLD.definition_id OR NEW.academic_year <> OLD.academic_year) THEN
            RAISE EXCEPTION 'an event''s activity and year are fixed once it leaves DRAFT'
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NEW;
    END IF;

    IF v_role IS NULL OR v_role = '' OR v_user IS NULL OR v_user = '' THEN
        RAISE EXCEPTION 'status change requires app.actor_role and app.actor_user to be set'
            USING ERRCODE = 'check_violation';
    END IF;

    SELECT d.kind INTO v_kind FROM activity_definition d WHERE d.id = NEW.definition_id;

    IF NOT actor_acts_on_any_programme(v_role, v_user) THEN
        RAISE EXCEPTION 'role % user % acts on no programme', v_role, v_user
            USING ERRCODE = 'check_violation';
    END IF;

    SELECT t.requires_reason INTO v_requires_reason
      FROM activity_event_allowed_transition t
     WHERE t.from_status = OLD.status AND t.to_status = NEW.status AND t.actor_role = v_role
       AND (t.kind IS NULL OR t.kind = v_kind);
    IF NOT FOUND THEN
        RAISE EXCEPTION 'illegal transition % -> % for role % on a %', OLD.status, NEW.status, v_role, v_kind
            USING ERRCODE = 'check_violation';
    END IF;
    IF v_requires_reason AND v_note IS NULL THEN
        RAISE EXCEPTION 'transition % -> % requires a reason', OLD.status, NEW.status
            USING ERRCODE = 'check_violation';
    END IF;

    -- Diagram A.1: announced with a deadline („Пораката треба да содржи рок“).
    IF NEW.status = 'OPEN' AND (NEW.submission_deadline IS NULL OR NEW.submission_deadline <= now()) THEN
        RAISE EXCEPTION 'дијаграм А.1: настанот се отвора со иден краен рок за пријавување'
            USING ERRCODE = 'check_violation';
    END IF;
    -- Diagram A.1: the школа returns „датум и претставник“.
    IF NEW.status = 'SCHEDULED' AND (NEW.held_on IS NULL OR NEW.school_representative_id IS NULL) THEN
        RAISE EXCEPTION 'дијаграм А.1: закажувањето бара датум и претставник од школата'
            USING ERRCODE = 'check_violation';
    END IF;
    -- Art. 42(4): „датумот на одржување на конференцијата, местото и агендата“.
    IF NEW.status = 'PUBLISHED' AND (NEW.held_on IS NULL OR NEW.venue IS NULL) THEN
        RAISE EXCEPTION 'чл. 42 ст. 4: се објавуваат датумот и местото на одржување'
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.status = 'HELD' AND NEW.held_on IS NULL THEN
        RAISE EXCEPTION 'a held event has a date' USING ERRCODE = 'check_violation';
    END IF;

    INSERT INTO activity_event_status_change (event_id, from_status, to_status, actor_role, actor_user, note)
    VALUES (NEW.id, OLD.status, NEW.status, v_role, v_user, v_note);
    NEW.updated_at := now();
    RETURN NEW;
END; $$;


-- V77's submission guard: any enrolled doctoral student applies to a shared event, and the
-- organiser acts on the submissions of the student's programme.
CREATE OR REPLACE FUNCTION enforce_activity_submission() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_role    TEXT := current_setting('app.actor_role', true);
    v_user    TEXT := current_setting('app.actor_user', true);
    v_note    TEXT := NULLIF(current_setting('app.transition_note', true), '');
    v_kind    TEXT;
    v_program BIGINT;
    v_event_status TEXT;
    v_deadline TIMESTAMPTZ;
    v_edge    activity_submission_allowed_transition%ROWTYPE;
BEGIN
    SELECT d.kind, e.status, e.submission_deadline
      INTO v_kind, v_event_status, v_deadline
      FROM activity_event e JOIN activity_definition d ON d.id = e.definition_id
     WHERE e.id = NEW.event_id;
    v_program := doctoral_student_programme(NEW.doctoral_student_id);

    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'DRAFT' THEN
            RAISE EXCEPTION 'a submission starts as DRAFT' USING ERRCODE = 'check_violation';
        END IF;
        IF NOT EXISTS (SELECT 1 FROM doctoral_student ds
                        WHERE ds.id = NEW.doctoral_student_id AND ds.academic_status = 'ENROLLED_DOCTORAL') THEN
            RAISE EXCEPTION 'чл. 42: пријава на настан, додека студира'
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NEW;
    END IF;

    IF NEW.doctoral_student_id <> OLD.doctoral_student_id OR NEW.event_id <> OLD.event_id THEN
        RAISE EXCEPTION 'a submission keeps its student and event' USING ERRCODE = 'check_violation';
    END IF;

    IF NEW.status IS NOT DISTINCT FROM OLD.status THEN
        IF OLD.status NOT IN ('DRAFT', 'RETURNED')
           AND (NEW.title <> OLD.title
                OR NEW.page_count IS DISTINCT FROM OLD.page_count
                OR NEW.prerequisite_submission_id IS DISTINCT FROM OLD.prerequisite_submission_id) THEN
            RAISE EXCEPTION 'a submission is edited only as a draft or after it is returned'
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NEW;
    END IF;

    IF v_role IS NULL OR v_role = '' OR v_user IS NULL OR v_user = '' THEN
        RAISE EXCEPTION 'status change requires app.actor_role and app.actor_user to be set'
            USING ERRCODE = 'check_violation';
    END IF;

    SELECT * INTO v_edge FROM activity_submission_allowed_transition t
     WHERE t.from_status = OLD.status AND t.to_status = NEW.status AND t.actor_role = v_role
       AND (t.kind IS NULL OR t.kind = v_kind);
    IF NOT FOUND THEN
        RAISE EXCEPTION 'illegal transition % -> % for role % on a %', OLD.status, NEW.status, v_role, v_kind
            USING ERRCODE = 'check_violation';
    END IF;

    IF v_role = 'CANDIDATE' THEN
        IF NOT activity_submission_owned_by(v_user, NEW.doctoral_student_id) THEN
            RAISE EXCEPTION 'a candidate acts only on their own submission' USING ERRCODE = 'check_violation';
        END IF;
    ELSIF v_edge.member_only THEN
        IF NOT EXISTS (SELECT 1 FROM commission c
                         JOIN commission_member m ON m.commission_id = c.id
                         JOIN app_user u ON u.id = m.app_user_id
                        WHERE c.submission_id = NEW.id AND c.status = 'APPROVED'
                          AND lower(u.username) = lower(v_user)) THEN
            RAISE EXCEPTION 'only a member of the submission''s approved commission takes this step'
                USING ERRCODE = 'check_violation';
        END IF;
    ELSIF NOT actor_may_act_on_programme(v_role, v_user, v_program) THEN
        RAISE EXCEPTION 'role % user % does not act on this programme', v_role, v_user
            USING ERRCODE = 'check_violation';
    END IF;

    IF NEW.status = 'UNDER_REVIEW' AND OLD.status = 'ACCEPTED'
       AND NOT EXISTS (SELECT 1 FROM commission c WHERE c.submission_id = NEW.id AND c.status = 'APPROVED') THEN
        RAISE EXCEPTION 'чл. 42 ст. 2: рецензијата почнува откако советот ќе ја одобри комисијата'
            USING ERRCODE = 'check_violation';
    END IF;

    IF v_edge.windowed AND NOT (v_event_status = 'OPEN' AND now() <= v_deadline) THEN
        RAISE EXCEPTION 'дијаграм А.1: пријавата се поднесува додека настанот е отворен, до крајниот рок'
            USING ERRCODE = 'check_violation';
    END IF;
    IF v_edge.requires_reason AND v_note IS NULL THEN
        RAISE EXCEPTION 'transition % -> % requires a reason', OLD.status, NEW.status
            USING ERRCODE = 'check_violation';
    END IF;

    INSERT INTO activity_submission_status_change (submission_id, from_status, to_status, actor_role, actor_user, note)
    VALUES (NEW.id, OLD.status, NEW.status, v_role, v_user, v_note);
    NEW.updated_at := now();
    RETURN NEW;
END; $$;


-- V77's composition check: the HEAD seat is a coordinator of the student's programme.
CREATE OR REPLACE FUNCTION commission_composition_issues(p_commission_id BIGINT) RETURNS SETOF TEXT LANGUAGE plpgsql STABLE AS $$
DECLARE
    v_submission BIGINT;
    v_kind       TEXT;
    v_program    BIGINT;
    v_school     BIGINT;
    v_mentor     BIGINT;
BEGIN
    SELECT c.submission_id, d.kind, doctoral_student_programme(s.doctoral_student_id), e.school_representative_id
      INTO v_submission, v_kind, v_program, v_school
      FROM commission c
      JOIN activity_submission s ON s.id = c.submission_id
      JOIN activity_event e ON e.id = s.event_id
      JOIN activity_definition d ON d.id = s.definition_id
     WHERE c.id = p_commission_id;

    IF (SELECT count(*) FROM commission_member m WHERE m.commission_id = p_commission_id) <> 3 THEN
        RETURN NEXT 'COUNT';
    END IF;

    v_mentor := commission_mentor_user(v_submission);
    IF v_mentor IS NULL THEN
        RETURN NEXT 'MENTOR_ACCOUNT';
    ELSIF NOT EXISTS (SELECT 1 FROM commission_member m
                       WHERE m.commission_id = p_commission_id AND m.app_user_id = v_mentor) THEN
        RETURN NEXT 'MENTOR';
    END IF;

    IF v_kind = 'CONFERENCE' THEN
        IF v_school IS NULL THEN
            RETURN NEXT 'SCHOOL_NOT_NAMED';
        ELSIF NOT EXISTS (SELECT 1 FROM commission_member m
                           WHERE m.commission_id = p_commission_id AND m.app_user_id = v_school) THEN
            RETURN NEXT 'SCHOOL';
        END IF;
        IF NOT EXISTS (SELECT 1 FROM commission_member m
                         JOIN app_user u ON u.id = m.app_user_id
                         JOIN app_user_study_program p ON p.app_user_id = u.id
                        WHERE m.commission_id = p_commission_id AND u.role = 'COORDINATOR'
                          AND p.study_program_id = v_program) THEN
            RETURN NEXT 'HEAD';
        END IF;
    END IF;
END; $$;


-- V77's commission guard: the council or coordinator acts on the student's programme.
CREATE OR REPLACE FUNCTION enforce_commission() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_role    TEXT := current_setting('app.actor_role', true);
    v_user    TEXT := current_setting('app.actor_user', true);
    v_note    TEXT := NULLIF(current_setting('app.transition_note', true), '');
    v_kind    TEXT;
    v_program BIGINT;
    v_sub_status TEXT;
    v_user_id BIGINT;
    v_requires_reason BOOLEAN;
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status <> 'DRAFT' THEN
            RAISE EXCEPTION 'only a draft commission is deleted' USING ERRCODE = 'check_violation';
        END IF;
        RETURN OLD;
    END IF;

    SELECT d.kind, doctoral_student_programme(s.doctoral_student_id), s.status INTO v_kind, v_program, v_sub_status
      FROM activity_submission s JOIN activity_definition d ON d.id = s.definition_id
     WHERE s.id = NEW.submission_id;

    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'DRAFT' OR NEW.proposed_by IS NOT NULL OR NEW.approved_by IS NOT NULL THEN
            RAISE EXCEPTION 'a commission starts as an empty DRAFT' USING ERRCODE = 'check_violation';
        END IF;
        IF v_sub_status <> 'ACCEPTED' THEN
            RAISE EXCEPTION 'дијаграм А.1: комисија се формира за прифатена пријава' USING ERRCODE = 'check_violation';
        END IF;
        RETURN NEW;
    END IF;

    IF NEW.submission_id <> OLD.submission_id THEN
        RAISE EXCEPTION 'a commission keeps its submission' USING ERRCODE = 'check_violation';
    END IF;

    IF NEW.status IS NOT DISTINCT FROM OLD.status THEN
        IF (NEW.proposed_by, NEW.proposed_role, NEW.proposed_at, NEW.approved_by, NEW.approved_role, NEW.approved_at)
           IS DISTINCT FROM
           (OLD.proposed_by, OLD.proposed_role, OLD.proposed_at, OLD.approved_by, OLD.approved_role, OLD.approved_at) THEN
            RAISE EXCEPTION 'the proposal and approval are recorded by the status change only'
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NEW;
    END IF;

    IF v_role IS NULL OR v_role = '' OR v_user IS NULL OR v_user = '' THEN
        RAISE EXCEPTION 'status change requires app.actor_role and app.actor_user to be set'
            USING ERRCODE = 'check_violation';
    END IF;

    SELECT t.requires_reason INTO v_requires_reason
      FROM commission_allowed_transition t
     WHERE t.from_status = OLD.status AND t.to_status = NEW.status AND t.actor_role = v_role AND t.kind = v_kind;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'illegal commission transition % -> % for role % on a %', OLD.status, NEW.status, v_role, v_kind
            USING ERRCODE = 'check_violation';
    END IF;
    IF v_requires_reason AND v_note IS NULL THEN
        RAISE EXCEPTION 'transition % -> % requires a reason', OLD.status, NEW.status
            USING ERRCODE = 'check_violation';
    END IF;

    SELECT u.id INTO v_user_id FROM app_user u WHERE lower(u.username) = lower(v_user);
    IF v_user_id IS NULL THEN
        RAISE EXCEPTION 'no account %', v_user USING ERRCODE = 'check_violation';
    END IF;
    IF v_role = 'MENTOR' THEN
        -- Diagram A.3: the student's own mentor, not any mentor.
        IF v_user_id IS DISTINCT FROM commission_mentor_user(NEW.submission_id) THEN
            RAISE EXCEPTION 'only the student''s mentor proposes their commission' USING ERRCODE = 'check_violation';
        END IF;
    ELSIF NOT actor_may_act_on_programme(v_role, v_user, v_program) THEN
        RAISE EXCEPTION 'role % user % does not act on this programme', v_role, v_user
            USING ERRCODE = 'check_violation';
    END IF;

    IF NEW.status IN ('PROPOSED', 'APPROVED') THEN
        IF v_sub_status <> 'ACCEPTED' THEN
            RAISE EXCEPTION 'дијаграм А.1: комисија се формира за прифатена пријава' USING ERRCODE = 'check_violation';
        END IF;
        PERFORM check_commission_composition(NEW.id);
    END IF;

    IF NEW.status = 'DRAFT' THEN
        NEW.proposed_by := NULL; NEW.proposed_role := NULL; NEW.proposed_at := NULL;
    END IF;
    IF NEW.status = 'PROPOSED' OR (NEW.status = 'APPROVED' AND OLD.status = 'DRAFT') THEN
        NEW.proposed_by := v_user_id; NEW.proposed_role := v_role; NEW.proposed_at := now();
    END IF;
    IF NEW.status = 'APPROVED' THEN
        NEW.approved_by := v_user_id; NEW.approved_role := v_role; NEW.approved_at := now();
    END IF;

    INSERT INTO commission_status_change (commission_id, from_status, to_status, actor_role, actor_user, note)
    VALUES (NEW.id, OLD.status, NEW.status, v_role, v_user, v_note);
    NEW.updated_at := now();
    RETURN NEW;
END; $$;


-- V78's seat: the HEAD is a coordinator of the student's programme, as the composition check reads it.
CREATE OR REPLACE FUNCTION conference_member_seat(p_submission_id BIGINT, p_user_id BIGINT) RETURNS TEXT
LANGUAGE sql STABLE AS $$
    SELECT CASE
        WHEN p_user_id = commission_mentor_user(p_submission_id) THEN 'MENTOR'
        WHEN p_user_id = e.school_representative_id THEN 'SCHOOL'
        WHEN EXISTS (SELECT 1 FROM app_user u JOIN app_user_study_program p ON p.app_user_id = u.id
                      WHERE u.id = p_user_id AND u.role = 'COORDINATOR'
                        AND p.study_program_id = doctoral_student_programme(s.doctoral_student_id))
            THEN 'HEAD'
    END
      FROM activity_submission s
      JOIN activity_event e ON e.id = s.event_id
     WHERE s.id = p_submission_id;
$$;
