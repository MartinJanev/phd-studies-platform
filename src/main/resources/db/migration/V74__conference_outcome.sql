-- V74__conference_outcome.sql
--
-- A42.5a (with the database side of A42.5b and A42.5d). The outcome of one candidate's
-- presentation at an annual conference, the commission's three signatures on it, and when the
-- conference event may be marked held and archived.
--
--   Art. 42(4)  the conference is valorised by the three-member commission (V73) and recorded in
--               a записник, one copy of which goes to the student's досие.
--   Diagram A.2 per candidate, in agenda order: call → ~10 min presentation → discussion →
--               evaluation „заедно со член од школата за докторски студии и менторот“ → „положил?“
--               да → записник со ОСВОЕНИ ЕКТС, не → записник со НЕОСВОЕНИ ЕКТС; „уште кандидати?“
--   Docx Y1-S2-09/10, Y2-S4-09, Y3-S6-09: „Валоризација и записник“, „Потпишување записник —
--               Комисија — Потпишан записник“.
--   Open question #11: a NOT_PASSED conference may be retaken at a later event.
--
-- ОСВОЕНИ ЕКТС = PASSED, НЕОСВОЕНИ ЕКТС = NOT_PASSED: the submission statuses V60 already has.
--
-- How an outcome is recorded:
--   1. A member of the submission's APPROVED commission records PASSED or NOT_PASSED
--      (conference_outcome). Who may is data: a member_only edge ACCEPTED → outcome for the
--      member's role in activity_submission_allowed_transition, seeded below for the three seats
--      of Art. 42(4) (DOCTORAL_BOARD, COORDINATOR, MENTOR).
--   2. Each of the three members signs it, in their own account (conference_outcome_signature).
--      A signature names the version of the record it attests, and keeps what the signed
--      document showed: the outcome, the signer's name, acting role and seat on the commission.
--   3. The third signature moves the submission ACCEPTED → PASSED / NOT_PASSED, through V73's
--      guard, by the member who signed last. A PASSED or NOT_PASSED conference submission without
--      all three signatures on the current version of a matching outcome is refused.
--   Changing a recorded outcome or its note before it is final clears its signatures and starts
--   a new version: a signature attests one record, and the note is printed on it. Once the
--   submission is PASSED or NOT_PASSED the outcome and signatures are final. Every step is in
--   conference_outcome_change.
--
-- CONCURRENCY (READ COMMITTED). Members sign at the same session, so the writes are serialised
-- on rows, always taken in this order:
--     conference_outcome  →  activity_submission  →  activity_event (FOR SHARE)
--   * signing locks the outcome row first: two last signatures cannot each miss the other, and a
--     signature cannot land on a record that is being changed. It names the version it attests;
--     a version changed meanwhile is refused (the member reads the record again).
--   * recording or changing locks the submission (a change already holds the outcome row), then
--     shares the event: a withdrawal, a first outcome by another member and → HELD wait for it.
--   * the final transition re-reads the outcome under a share lock.
-- Each guard re-reads after its lock: under READ COMMITTED a statement inside a trigger takes a
-- fresh snapshot, so it sees what the transaction it waited for committed.
--
-- WHEN (the HELD ambiguity). PSF-43 records the outcome „on a HELD event“; PSF-44 walks the agenda
-- and „then the event can go → HELD“. Reconciled reading — PROVISIONAL, see
-- seminars-conferences-tasks.md, "Decisions to confirm":
--   * the session runs while the event is PUBLISHED and its held_on has come; outcomes are
--     recorded, changed and signed then;
--   * → HELD requires every ACCEPTED candidate to have a recorded outcome (the agenda is done,
--     diagram A.2 „уште кандидати? не“);
--   * once HELD the outcomes are fixed: they are only signed (the records are completed after
--     the session). A correction after → HELD is not possible here;
--   * → ARCHIVED requires every record signed: no submission of the event is still ACCEPTED.
--   conference_event_gate() states both gates; the triggers and the lifecycle screen ask it.
--
-- Also PROVISIONAL: any member may record or change the outcome (all three must sign it anyway);
-- a candidate who did not present is recorded as NOT_PASSED, with a note (D12: „реализирана јавна
-- презентација“ is required for the credits; no separate „absent“ outcome is sourced); a student
-- may not withdraw once an outcome is recorded.
--
-- THE AGENDA. Every ACCEPTED conference submission is evaluated, with or without an
-- agenda_position: the intake assigns one on acceptance, and a candidate without one (data
-- written outside the intake) is listed last on the session screen rather than left out, and
-- still blocks → HELD until recorded.
--
-- AUDIT. conference_outcome_change is written only by these triggers, like every *_status_change
-- table in the schema, and like them it is not itself guarded against a direct UPDATE or DELETE.
--
-- ONE PASS PER OBLIGATION. A partial UNIQUE cannot reach the definition through the event (a
-- join), but V66 already keeps definition_id on activity_submission, tied to the event by the
-- composite FK (event_id, definition_id) ON UPDATE CASCADE, and the event's definition is fixed
-- once it leaves DRAFT (V59, V70). V66's activity_submission_one_obligation_uq already allows one
-- live-or-passed submission per student and obligation, NOT_PASSED and WITHDRAWN excluded, which
-- is what makes a retake possible (A42.5d). activity_submission_one_pass_uq below states PSF-43's
-- invariant on its own, so that relaxing V66 (for example to allow parallel attempts) cannot
-- admit a second pass.


-- ---- who may record and sign: member_only outcome edges ----------------------------------

INSERT INTO activity_submission_allowed_transition (from_status, to_status, actor_role, kind, member_only)
SELECT 'ACCEPTED', o.outcome, r.role, 'CONFERENCE', TRUE
  FROM (VALUES ('PASSED'), ('NOT_PASSED')) AS o (outcome)
 CROSS JOIN (VALUES ('DOCTORAL_BOARD'), ('COORDINATOR'), ('MENTOR')) AS r (role);


-- ---- one pass per student and obligation -------------------------------------------------

CREATE UNIQUE INDEX activity_submission_one_pass_uq
    ON activity_submission (doctoral_student_id, definition_id) WHERE status = 'PASSED';


-- ---- the tables --------------------------------------------------------------------------

CREATE TABLE conference_outcome (
    id            BIGINT      GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    submission_id BIGINT      NOT NULL,
    outcome       VARCHAR(32) NOT NULL,
    note          TEXT,
    -- who recorded (or last changed) it, in which role, and when; written by the guard
    recorded_by   BIGINT      NOT NULL,
    recorded_role VARCHAR(32) NOT NULL,
    recorded_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- 1 when recorded, +1 on every change; a signature attests one version. Written by the guard.
    version       INTEGER     NOT NULL DEFAULT 1,

    CONSTRAINT conference_outcome_submission_fk    FOREIGN KEY (submission_id) REFERENCES activity_submission (id),
    CONSTRAINT conference_outcome_recorded_by_fk   FOREIGN KEY (recorded_by) REFERENCES app_user (id),
    CONSTRAINT conference_outcome_recorded_role_fk FOREIGN KEY (recorded_role) REFERENCES actor_role (code),
    CONSTRAINT conference_outcome_outcome_ck       CHECK (outcome IN ('PASSED', 'NOT_PASSED')),
    CONSTRAINT conference_outcome_one_per_submission_uq UNIQUE (submission_id)
);

COMMENT ON TABLE conference_outcome IS
    'Art. 42(4), diagram A.2: the записник of one candidate at a conference — ОСВОЕНИ (PASSED) or НЕОСВОЕНИ (NOT_PASSED) ЕКТС.';


-- A signature keeps what the signed document showed, so that a later change of the student's
-- mentor, the event's school representative, or an account's name or role does not rewrite it.
-- Every column but outcome_id, app_user_id and outcome_version is written by the guard.
CREATE TABLE conference_outcome_signature (
    id              BIGINT       GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    outcome_id      BIGINT       NOT NULL,
    app_user_id     BIGINT       NOT NULL,
    -- the version of the record the member read and signs; must be the current one
    outcome_version INTEGER      NOT NULL,
    signed_outcome  VARCHAR(32)  NOT NULL,
    signed_role     VARCHAR(32)  NOT NULL,
    -- MENTOR, SCHOOL or HEAD (conference_member_seat); NULL if the member held none of them
    signed_seat     VARCHAR(16),
    signed_name     VARCHAR(255) NOT NULL,
    signed_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT conference_signature_outcome_fk FOREIGN KEY (outcome_id) REFERENCES conference_outcome (id),
    CONSTRAINT conference_signature_user_fk    FOREIGN KEY (app_user_id) REFERENCES app_user (id),
    CONSTRAINT conference_signature_role_fk    FOREIGN KEY (signed_role) REFERENCES actor_role (code),
    CONSTRAINT conference_signature_uq         UNIQUE (outcome_id, app_user_id)
);


-- The audit of an outcome: recorded, changed, signed, and signatures cleared by a change.
CREATE TABLE conference_outcome_change (
    id             BIGINT       GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    outcome_id     BIGINT       NOT NULL,
    action         VARCHAR(16)  NOT NULL,
    outcome        VARCHAR(32)  NOT NULL,
    -- the member whose signature was added or cleared
    signer_user_id BIGINT,
    actor_role     VARCHAR(32)  NOT NULL,
    actor_user     VARCHAR(255) NOT NULL,
    note           TEXT,
    changed_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT conference_change_outcome_fk FOREIGN KEY (outcome_id) REFERENCES conference_outcome (id),
    CONSTRAINT conference_change_status_fk  FOREIGN KEY (outcome) REFERENCES activity_submission_status (code),
    CONSTRAINT conference_change_signer_fk  FOREIGN KEY (signer_user_id) REFERENCES app_user (id),
    CONSTRAINT conference_change_role_fk    FOREIGN KEY (actor_role) REFERENCES actor_role (code),
    CONSTRAINT conference_change_action_ck  CHECK (action IN ('RECORDED', 'CHANGED', 'SIGNED', 'UNSIGNED')),
    CONSTRAINT conference_change_signer_ck  CHECK ((signer_user_id IS NOT NULL) = (action IN ('SIGNED', 'UNSIGNED')))
);

CREATE INDEX conference_change_outcome_ix ON conference_outcome_change (outcome_id);


-- ---- helpers -----------------------------------------------------------------------------

-- The account of p_username if it sits on the submission's APPROVED commission, else NULL.
CREATE FUNCTION conference_member_account(p_submission_id BIGINT, p_username TEXT) RETURNS BIGINT
LANGUAGE sql STABLE AS $$
    SELECT u.id FROM commission c
      JOIN commission_member m ON m.commission_id = c.id
      JOIN app_user u ON u.id = m.app_user_id
     WHERE c.submission_id = p_submission_id AND c.status = 'APPROVED'
       AND lower(u.username) = lower(p_username);
$$;

-- The seat of Art. 42(4) a member holds on the submission's commission, as V73's composition
-- check reads it: the student's MENTOR, the event's SCHOOL representative, or the HEAD (a
-- COORDINATOR of the programme). Recorded on each signature; the screens show it for the rest.
CREATE FUNCTION conference_member_seat(p_submission_id BIGINT, p_user_id BIGINT) RETURNS TEXT
LANGUAGE sql STABLE AS $$
    SELECT CASE
        WHEN p_user_id = commission_mentor_user(p_submission_id) THEN 'MENTOR'
        WHEN p_user_id = e.school_representative_id THEN 'SCHOOL'
        WHEN EXISTS (SELECT 1 FROM app_user u JOIN app_user_study_program p ON p.app_user_id = u.id
                      WHERE u.id = p_user_id AND u.role = 'COORDINATOR' AND p.study_program_id = d.study_program_id)
            THEN 'HEAD'
    END
      FROM activity_submission s
      JOIN activity_event e ON e.id = s.event_id
      JOIN activity_definition d ON d.id = s.definition_id
     WHERE s.id = p_submission_id;
$$;

-- Diagram A.2: the session is on — the event is PUBLISHED and its date has come. Signing
-- (p_action SIGN) continues once it is HELD; recording and changing (RECORD) do not.
CREATE FUNCTION conference_session_open(p_event_id BIGINT, p_action TEXT) RETURNS BOOLEAN LANGUAGE sql STABLE AS $$
    SELECT EXISTS (SELECT 1 FROM activity_event e
                    WHERE e.id = p_event_id AND e.held_on IS NOT NULL AND e.held_on <= now()
                      AND (e.status = 'PUBLISHED' OR (p_action = 'SIGN' AND e.status = 'HELD')));
$$;

-- Why p_username, acting as p_role, may not RECORD (or change) p_outcome, or SIGN the record of
-- p_outcome, on the submission now; NULL if it may. The guards below raise these, and the
-- session screen asks the same question, so they agree.
--   NOT_CONFERENCE   not a conference submission
--   NOT_ON_AGENDA    not an ACCEPTED submission (already final, withdrawn, not accepted, …)
--   SESSION_CLOSED   the event is not in session for this action
--   NOT_MEMBER       the actor is not on the submission's approved commission
--   ROLE             no member_only edge ACCEPTED → outcome for the actor's role
CREATE FUNCTION conference_outcome_refusal(p_submission_id BIGINT, p_outcome TEXT, p_role TEXT, p_username TEXT,
                                           p_action TEXT)
RETURNS TEXT LANGUAGE plpgsql STABLE AS $$
DECLARE
    v_kind   TEXT;
    v_status TEXT;
    v_event  BIGINT;
BEGIN
    SELECT d.kind, s.status, s.event_id INTO v_kind, v_status, v_event
      FROM activity_submission s JOIN activity_definition d ON d.id = s.definition_id
     WHERE s.id = p_submission_id;
    IF v_kind IS DISTINCT FROM 'CONFERENCE' THEN RETURN 'NOT_CONFERENCE'; END IF;
    IF v_status <> 'ACCEPTED' THEN RETURN 'NOT_ON_AGENDA'; END IF;
    IF NOT conference_session_open(v_event, p_action) THEN RETURN 'SESSION_CLOSED'; END IF;
    IF conference_member_account(p_submission_id, p_username) IS NULL THEN RETURN 'NOT_MEMBER'; END IF;
    IF NOT EXISTS (SELECT 1 FROM activity_submission_allowed_transition t
                    WHERE t.from_status = 'ACCEPTED' AND t.to_status = p_outcome AND t.actor_role = p_role
                      AND t.member_only AND (t.kind IS NULL OR t.kind = 'CONFERENCE')) THEN
        RETURN 'ROLE';
    END IF;
    RETURN NULL;
END; $$;

CREATE FUNCTION raise_conference_outcome_refusal(p_refusal TEXT) RETURNS VOID LANGUAGE plpgsql AS $$
BEGIN
    IF p_refusal IS NULL THEN RETURN; END IF;
    RAISE EXCEPTION '%', CASE p_refusal
        WHEN 'NOT_CONFERENCE' THEN 'чл. 42 ст. 4: записник со ОСВОЕНИ / НЕОСВОЕНИ ЕКТС се води за конференција'
        WHEN 'NOT_ON_AGENDA'  THEN 'дијаграм А.2: исходот се запишува за прифатен кандидат на агендата, додека не е конечен'
        WHEN 'SESSION_CLOSED' THEN 'дијаграм А.2: исходот се запишува на објавената конференција, откако ќе започне, а се потпишува до архивирањето'
        WHEN 'NOT_MEMBER'     THEN 'only a member of the submission''s approved commission records and signs its outcome'
        WHEN 'ROLE'           THEN 'no member_only edge to this outcome for the acting role'
    END USING ERRCODE = 'check_violation';
END; $$;

CREATE FUNCTION conference_require_actor() RETURNS VOID LANGUAGE plpgsql AS $$
BEGIN
    IF NULLIF(current_setting('app.actor_role', true), '') IS NULL
       OR NULLIF(current_setting('app.actor_user', true), '') IS NULL THEN
        RAISE EXCEPTION 'a conference outcome requires app.actor_role and app.actor_user to be set'
            USING ERRCODE = 'check_violation';
    END IF;
END; $$;

-- The HELD and ARCHIVED gates of a conference event: the name of the gate that refuses
-- p_to_status now, or NULL. The event triggers raise it; the lifecycle and session screens show it.
CREATE FUNCTION conference_event_gate(p_event_id BIGINT, p_to_status TEXT) RETURNS TEXT LANGUAGE sql STABLE AS $$
    SELECT CASE
        WHEN NOT EXISTS (SELECT 1 FROM activity_event e JOIN activity_definition d ON d.id = e.definition_id
                          WHERE e.id = p_event_id AND d.kind = 'CONFERENCE') THEN NULL
        WHEN p_to_status = 'HELD' AND EXISTS (
            SELECT 1 FROM activity_submission s
             WHERE s.event_id = p_event_id AND s.status = 'ACCEPTED'
               AND NOT EXISTS (SELECT 1 FROM conference_outcome o WHERE o.submission_id = s.id))
            THEN 'activity_event_agenda_done_tg'
        WHEN p_to_status = 'ARCHIVED' AND EXISTS (
            SELECT 1 FROM activity_submission s WHERE s.event_id = p_event_id AND s.status = 'ACCEPTED')
            THEN 'activity_event_minutes_signed_tg'
    END;
$$;


-- ---- conference_outcome: recorded and changed by a member --------------------------------

CREATE FUNCTION enforce_conference_outcome() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_role TEXT := current_setting('app.actor_role', true);
    v_user TEXT := current_setting('app.actor_user', true);
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'a recorded outcome is changed, never deleted' USING ERRCODE = 'check_violation';
    END IF;
    PERFORM conference_require_actor();
    NEW.note := NULLIF(btrim(NEW.note), '');

    IF TG_OP = 'UPDATE' THEN
        IF NEW.submission_id <> OLD.submission_id THEN
            RAISE EXCEPTION 'an outcome keeps its submission' USING ERRCODE = 'check_violation';
        END IF;
        IF NEW.outcome = OLD.outcome AND NEW.note IS NOT DISTINCT FROM OLD.note THEN
            IF (NEW.recorded_by, NEW.recorded_role, NEW.recorded_at, NEW.version)
               IS DISTINCT FROM (OLD.recorded_by, OLD.recorded_role, OLD.recorded_at, OLD.version) THEN
                RAISE EXCEPTION 'who recorded the outcome is written by the guard only' USING ERRCODE = 'check_violation';
            END IF;
            RETURN NEW;
        END IF;
    END IF;

    -- Lock order (header): this UPDATE already holds the outcome row; then the submission, then
    -- the event. The refusal below reads them after the locks.
    PERFORM 1 FROM activity_submission s WHERE s.id = NEW.submission_id FOR NO KEY UPDATE;
    PERFORM 1 FROM activity_event e
     WHERE e.id = (SELECT s.event_id FROM activity_submission s WHERE s.id = NEW.submission_id) FOR SHARE;
    PERFORM raise_conference_outcome_refusal(
        conference_outcome_refusal(NEW.submission_id, NEW.outcome, v_role, v_user, 'RECORD'));

    NEW.recorded_by   := conference_member_account(NEW.submission_id, v_user);
    NEW.recorded_role := v_role;
    NEW.recorded_at   := now();

    IF TG_OP = 'INSERT' THEN
        NEW.version := 1;
    ELSE
        NEW.version := OLD.version + 1;
        -- A signature attests one version of the record, note included: a change clears them,
        -- and each is logged as UNSIGNED.
        DELETE FROM conference_outcome_signature WHERE outcome_id = NEW.id;
    END IF;
    RETURN NEW;
END; $$;

CREATE TRIGGER conference_outcome_guard_tg
    BEFORE INSERT OR UPDATE OR DELETE ON conference_outcome
    FOR EACH ROW EXECUTE FUNCTION enforce_conference_outcome();

CREATE FUNCTION log_conference_outcome() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'UPDATE' AND NEW.version = OLD.version THEN
        RETURN NULL;
    END IF;
    INSERT INTO conference_outcome_change (outcome_id, action, outcome, actor_role, actor_user, note)
    VALUES (NEW.id, CASE TG_OP WHEN 'INSERT' THEN 'RECORDED' ELSE 'CHANGED' END, NEW.outcome,
            current_setting('app.actor_role', true), current_setting('app.actor_user', true), NEW.note);
    RETURN NULL;
END; $$;

CREATE TRIGGER conference_outcome_log_tg
    AFTER INSERT OR UPDATE ON conference_outcome
    FOR EACH ROW EXECUTE FUNCTION log_conference_outcome();


-- ---- conference_outcome_signature: each member signs once, for themselves -----------------

CREATE FUNCTION enforce_conference_signature() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_role    TEXT := current_setting('app.actor_role', true);
    v_user    TEXT := current_setting('app.actor_user', true);
    v_sub     BIGINT;
    v_outcome TEXT;
    v_version INTEGER;
    v_status  TEXT;
BEGIN
    IF TG_OP = 'UPDATE' THEN
        RAISE EXCEPTION 'a signature is never changed' USING ERRCODE = 'check_violation';
    END IF;

    IF TG_OP = 'DELETE' THEN
        -- Only a change of the outcome clears signatures (enforce_conference_outcome, one level
        -- up, which holds the outcome and submission rows).
        IF pg_trigger_depth() < 2 THEN
            RAISE EXCEPTION 'a signature is cleared only by changing the outcome' USING ERRCODE = 'check_violation';
        END IF;
        SELECT s.status INTO v_status
          FROM conference_outcome o JOIN activity_submission s ON s.id = o.submission_id
         WHERE o.id = OLD.outcome_id;
        IF v_status IS DISTINCT FROM 'ACCEPTED' THEN
            RAISE EXCEPTION 'the записник is final once all three have signed' USING ERRCODE = 'check_violation';
        END IF;
        RETURN OLD;
    END IF;

    PERFORM conference_require_actor();
    -- Lock order (header): the outcome row first. A concurrent signature or change waits here,
    -- and everything below reads what it committed.
    SELECT o.submission_id, o.outcome, o.version INTO v_sub, v_outcome, v_version
      FROM conference_outcome o WHERE o.id = NEW.outcome_id FOR NO KEY UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'no outcome %', NEW.outcome_id USING ERRCODE = 'foreign_key_violation';
    END IF;
    IF NEW.outcome_version IS DISTINCT FROM v_version THEN
        RAISE EXCEPTION 'violates constraint "conference_signature_guard_tg": the record changed since it was read (version % is now %)',
            NEW.outcome_version, v_version
            USING ERRCODE = 'check_violation', CONSTRAINT = 'conference_signature_guard_tg';
    END IF;
    PERFORM raise_conference_outcome_refusal(conference_outcome_refusal(v_sub, v_outcome, v_role, v_user, 'SIGN'));
    IF NEW.app_user_id IS DISTINCT FROM conference_member_account(v_sub, v_user) THEN
        RAISE EXCEPTION 'a member signs only for themselves' USING ERRCODE = 'check_violation';
    END IF;

    NEW.signed_outcome := v_outcome;
    NEW.signed_role    := v_role;
    NEW.signed_seat    := conference_member_seat(v_sub, NEW.app_user_id);
    NEW.signed_name    := (SELECT u.full_name FROM app_user u WHERE u.id = NEW.app_user_id);
    NEW.signed_at      := now();
    RETURN NEW;
END; $$;

CREATE TRIGGER conference_signature_guard_tg
    BEFORE INSERT OR UPDATE OR DELETE ON conference_outcome_signature
    FOR EACH ROW EXECUTE FUNCTION enforce_conference_signature();

-- Logs the signature, and on the last one moves the submission to its outcome, by the last
-- signer through V73's guard (which writes the submission's own history).
CREATE FUNCTION after_conference_signature() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_sub     BIGINT;
    v_outcome TEXT;
    v_version INTEGER;
    v_row     conference_outcome_signature%ROWTYPE;
BEGIN
    IF TG_OP = 'DELETE' THEN v_row := OLD; ELSE v_row := NEW; END IF;
    SELECT o.submission_id, o.outcome, o.version INTO v_sub, v_outcome, v_version
      FROM conference_outcome o WHERE o.id = v_row.outcome_id;

    INSERT INTO conference_outcome_change (outcome_id, action, outcome, signer_user_id, actor_role, actor_user)
    VALUES (v_row.outcome_id, CASE TG_OP WHEN 'DELETE' THEN 'UNSIGNED' ELSE 'SIGNED' END,
            CASE TG_OP WHEN 'DELETE' THEN OLD.signed_outcome ELSE v_outcome END,
            v_row.app_user_id, current_setting('app.actor_role', true), current_setting('app.actor_user', true));

    -- Every member of the APPROVED commission has signed this version: the записник is final.
    IF TG_OP = 'INSERT' AND NOT EXISTS (
        SELECT 1 FROM commission c JOIN commission_member m ON m.commission_id = c.id
         WHERE c.submission_id = v_sub AND c.status = 'APPROVED'
           AND NOT EXISTS (SELECT 1 FROM conference_outcome_signature g
                            WHERE g.outcome_id = v_row.outcome_id AND g.app_user_id = m.app_user_id
                              AND g.outcome_version = v_version)) THEN
        UPDATE activity_submission SET status = v_outcome WHERE id = v_sub;
    END IF;
    RETURN NULL;
END; $$;

CREATE TRIGGER conference_signature_after_tg
    AFTER INSERT OR DELETE ON conference_outcome_signature
    FOR EACH ROW EXECUTE FUNCTION after_conference_signature();


-- ---- activity_submission: a conference outcome needs the signed записник -------------------

CREATE FUNCTION enforce_conference_submission_outcome() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_kind    TEXT;
    v_outcome conference_outcome%ROWTYPE;
BEGIN
    IF NEW.status IS NOT DISTINCT FROM OLD.status THEN
        RETURN NEW;
    END IF;
    SELECT d.kind INTO v_kind FROM activity_definition d WHERE d.id = NEW.definition_id;
    IF v_kind <> 'CONFERENCE' THEN
        RETURN NEW;
    END IF;

    IF NEW.status IN ('PASSED', 'NOT_PASSED') THEN
        -- Re-read the record under a share lock: a change in flight is waited for, not missed.
        -- (The signing path already holds the row; a direct UPDATE takes the lock here.)
        SELECT * INTO v_outcome FROM conference_outcome o WHERE o.submission_id = NEW.id FOR SHARE;
        IF v_outcome.id IS NULL OR v_outcome.outcome <> NEW.status
           OR (SELECT count(*) FROM commission c JOIN commission_member m ON m.commission_id = c.id
                WHERE c.submission_id = NEW.id AND c.status = 'APPROVED') <> 3
           OR EXISTS (SELECT 1 FROM commission c JOIN commission_member m ON m.commission_id = c.id
                       WHERE c.submission_id = NEW.id AND c.status = 'APPROVED'
                         AND NOT EXISTS (SELECT 1 FROM conference_outcome_signature g
                                          WHERE g.outcome_id = v_outcome.id AND g.app_user_id = m.app_user_id
                                            AND g.outcome_version = v_outcome.version
                                            AND g.signed_outcome = v_outcome.outcome)) THEN
            RAISE EXCEPTION 'чл. 42 ст. 4: записникот со исходот го потпишуваат сите тројца членови на комисијата'
                USING ERRCODE = 'check_violation';
        END IF;
    ELSIF NEW.status = 'WITHDRAWN'
          AND EXISTS (SELECT 1 FROM conference_outcome o WHERE o.submission_id = NEW.id) THEN
        -- PROVISIONAL: once the commission has recorded an outcome, the student cannot withdraw from it.
        -- A first outcome in flight holds this row (enforce_conference_outcome), so it is seen here.
        RAISE EXCEPTION 'the commission has recorded an outcome; the submission is no longer withdrawn'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END; $$;

CREATE TRIGGER activity_submission_outcome_tg
    BEFORE UPDATE OF status ON activity_submission
    FOR EACH ROW EXECUTE FUNCTION enforce_conference_submission_outcome();


-- ---- activity_event: HELD when the agenda is done, ARCHIVED when every record is signed ---

CREATE FUNCTION enforce_conference_agenda_done() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status IS DISTINCT FROM OLD.status AND NEW.status = 'HELD'
       AND conference_event_gate(NEW.id, 'HELD') IS NOT NULL THEN
        RAISE EXCEPTION 'violates constraint "activity_event_agenda_done_tg"'
            USING ERRCODE = 'check_violation', CONSTRAINT = 'activity_event_agenda_done_tg';
    END IF;
    RETURN NEW;
END; $$;

CREATE TRIGGER activity_event_agenda_done_tg
    BEFORE UPDATE OF status ON activity_event
    FOR EACH ROW EXECUTE FUNCTION enforce_conference_agenda_done();

CREATE FUNCTION enforce_conference_minutes_signed() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status IS DISTINCT FROM OLD.status AND NEW.status = 'ARCHIVED'
       AND conference_event_gate(NEW.id, 'ARCHIVED') IS NOT NULL THEN
        RAISE EXCEPTION 'violates constraint "activity_event_minutes_signed_tg"'
            USING ERRCODE = 'check_violation', CONSTRAINT = 'activity_event_minutes_signed_tg';
    END IF;
    RETURN NEW;
END; $$;

CREATE TRIGGER activity_event_minutes_signed_tg
    BEFORE UPDATE OF status ON activity_event
    FOR EACH ROW EXECUTE FUNCTION enforce_conference_minutes_signed();
