-- V2__status_machine_audit_and_guard.sql
--
-- The application status machine, enforced in the database: a structured audit trail
-- (invariant 6), structured rejection reasons (invariant 5), and an unbypassable
-- transition guard (the argument in docs/notes/guard-bypass-in-magisterski.md).
--
-- KEY DESIGN — policy is data, mechanism is fixed. The legal edges live as ROWS in
-- allowed_transition, not as literals in the trigger. Correcting the state machine is
-- therefore a later migration that INSERTs/DELETEs a row, never a rewrite of logic.
-- The decisions behind the specific edges (D1–D6) are recorded, with their reversal
-- cost, in docs/notes/v2-transition-map-DRAFT.md. They are reversible defaults, not
-- settled law — several await the professor (see docs/notes/open-regulatory-questions.md).


-- ---------------------------------------------------------------------------
-- Lookup tables (single source of truth; FK targets)
-- ---------------------------------------------------------------------------

-- The 14 states from CLAUDE.md. Replaces V1's inline CHECK on application.status
-- with a real FK (see the ALTER below) — one authoritative set of statuses.
CREATE TABLE application_status (
    code        VARCHAR(32) PRIMARY KEY,
    is_terminal BOOLEAN     NOT NULL DEFAULT FALSE,
    sort_order  SMALLINT    NOT NULL,
    CONSTRAINT application_status_sort_uq UNIQUE (sort_order)
);

INSERT INTO application_status (code, is_terminal, sort_order) VALUES
    ('DRAFT',                        FALSE,  1),
    ('SUBMITTED',                    FALSE,  2),
    ('UNDER_ADMINISTRATIVE_REVIEW',  FALSE,  3),
    ('UNDER_ACADEMIC_REVIEW',        FALSE,  4),
    ('ELIGIBLE',                     FALSE,  5),
    ('INELIGIBLE',                   FALSE,  6),
    ('RANKED',                       FALSE,  7),
    ('PRELIMINARY_ACCEPTED',         FALSE,  8),
    ('PRELIMINARY_REJECTED',         FALSE,  9),
    ('APPEAL_SUBMITTED',             FALSE, 10),
    ('FINAL_ACCEPTED',               FALSE, 11),
    ('FINAL_REJECTED',               TRUE,  12),
    ('ENROLLED',                     TRUE,  13),
    ('WITHDRAWN',                    TRUE,  14);

-- Actor roles that drive transitions (the workflow subset of CLAUDE.md's actor list;
-- Mentor is V3, the system/website admins do not move applications).
CREATE TABLE actor_role (
    code        VARCHAR(32)  PRIMARY KEY,
    description VARCHAR(255) NOT NULL   -- internal English gloss; UI label comes via i18n keyed by code
);

INSERT INTO actor_role (code, description) VALUES
    ('CANDIDATE',      'Кандидат — the applicant'),
    ('ADMIN_OFFICE',   'Административна служба — completeness/administrative check'),
    ('COORDINATOR',    'Координатор на студиска програма — operational management of the конкурс'),
    ('SP_COUNCIL',     'Совет на студиска програма — academic decisions, ranking, preliminary list, appeals'),
    ('DOCTORAL_BOARD', 'Стручен совет за докторски студии — determines the final list (Art. 29(2))');

-- Structured rejection reasons (invariant 5): free text alone is forbidden.
CREATE TABLE application_rejection_reason (
    code        VARCHAR(48)  PRIMARY KEY,
    description VARCHAR(255) NOT NULL   -- internal English gloss; UI label via i18n keyed by code
);

INSERT INTO application_rejection_reason (code, description) VALUES
    ('INCOMPLETE_DOCUMENTS',          'Documentation incomplete'),
    ('INSUFFICIENT_ECTS',             'U1: fewer ECTS than required'),
    ('INSUFFICIENT_GPA',              'U2: GPA below threshold in at least one cycle (Art. 21 посебно)'),
    ('NO_ENGLISH_PROOF',              'U3: no valid B2 English proof'),
    ('PRIOR_STUDIES_NOT_APPROPRIATE', 'U4: prior studies judged not appropriate by the council'),
    ('ADDITIONAL_CONDITIONS_UNMET',   'U5: additional per-programme conditions unmet'),
    ('NO_MENTOR_CAPACITY',            'No accredited mentor with a free slot (Art. 20(3))'),
    ('APPEAL_DISMISSED',              'Appeal considered and dismissed by the council');


-- ---------------------------------------------------------------------------
-- Migrate application.status from an inline CHECK (V1) to a real FK
-- ---------------------------------------------------------------------------
-- V1 constrained status with a CHECK list. Now that the set of statuses is a table,
-- the column references it — one place to change the set, and referential integrity.
ALTER TABLE application DROP CONSTRAINT application_status_ck;
ALTER TABLE application
    ADD CONSTRAINT application_status_fk
    FOREIGN KEY (status) REFERENCES application_status (code);


-- ---------------------------------------------------------------------------
-- allowed_transition — the legal edges of the state machine, as DATA
-- ---------------------------------------------------------------------------
CREATE TABLE allowed_transition (
    from_status     VARCHAR(32) NOT NULL REFERENCES application_status (code),
    to_status       VARCHAR(32) NOT NULL REFERENCES application_status (code),
    actor_role      VARCHAR(32) NOT NULL REFERENCES actor_role (code),

    -- transitions to a rejection state must carry a structured reason (invariant 5)
    requires_reason BOOLEAN     NOT NULL DEFAULT FALSE,

    PRIMARY KEY (from_status, to_status, actor_role),
    CONSTRAINT allowed_transition_no_self_ck CHECK (from_status <> to_status)
);

-- The forward path and its branches (map rows T1–T17; see the map doc).
INSERT INTO allowed_transition (from_status, to_status, actor_role, requires_reason) VALUES
    ('DRAFT',                       'SUBMITTED',                   'CANDIDATE',      FALSE), -- T1
    ('SUBMITTED',                   'UNDER_ADMINISTRATIVE_REVIEW', 'ADMIN_OFFICE',   FALSE), -- T2
    ('UNDER_ADMINISTRATIVE_REVIEW', 'UNDER_ACADEMIC_REVIEW',       'ADMIN_OFFICE',   FALSE), -- T3
    ('UNDER_ADMINISTRATIVE_REVIEW', 'INELIGIBLE',                  'ADMIN_OFFICE',   TRUE),  -- T4
    ('UNDER_ACADEMIC_REVIEW',       'ELIGIBLE',                    'SP_COUNCIL',     FALSE), -- T5
    ('UNDER_ACADEMIC_REVIEW',       'INELIGIBLE',                  'SP_COUNCIL',     TRUE),  -- T6
    ('ELIGIBLE',                    'RANKED',                      'SP_COUNCIL',     FALSE), -- T7
    ('RANKED',                      'PRELIMINARY_ACCEPTED',        'SP_COUNCIL',     FALSE), -- T8
    ('RANKED',                      'PRELIMINARY_REJECTED',        'SP_COUNCIL',     FALSE), -- T9
    ('PRELIMINARY_ACCEPTED',        'FINAL_ACCEPTED',              'DOCTORAL_BOARD', FALSE), -- T10
    ('PRELIMINARY_REJECTED',        'APPEAL_SUBMITTED',            'CANDIDATE',      FALSE), -- T11
    ('INELIGIBLE',                  'APPEAL_SUBMITTED',            'CANDIDATE',      FALSE), -- T12 (D1: ineligible IS appealable)
    ('APPEAL_SUBMITTED',            'PRELIMINARY_ACCEPTED',        'SP_COUNCIL',     FALSE), -- T13 (D2: route back, Board finalises)
    ('APPEAL_SUBMITTED',            'PRELIMINARY_REJECTED',        'SP_COUNCIL',     TRUE),  -- T14
    ('PRELIMINARY_REJECTED',        'FINAL_REJECTED',              'DOCTORAL_BOARD', FALSE), -- T15
    ('INELIGIBLE',                  'FINAL_REJECTED',              'DOCTORAL_BOARD', FALSE), -- T16
    ('FINAL_ACCEPTED',              'ENROLLED',                    'CANDIDATE',      FALSE); -- T17

-- T18 — WITHDRAWN reachable from every non-terminal state, by the candidate or by staff
-- (D3). Generated rather than hand-listed so the source set is obvious and easy to edit.
INSERT INTO allowed_transition (from_status, to_status, actor_role, requires_reason)
SELECT s.code, 'WITHDRAWN', r.code, FALSE
FROM application_status s
CROSS JOIN (VALUES ('CANDIDATE'), ('COORDINATOR')) AS r(code)
WHERE s.is_terminal = FALSE
  AND s.code <> 'WITHDRAWN';


-- ---------------------------------------------------------------------------
-- application_status_change — the audit trail (invariant 6), as columns
-- ---------------------------------------------------------------------------
CREATE TABLE application_status_change (
    id             BIGINT       GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    application_id BIGINT       NOT NULL,
    from_status    VARCHAR(32)  NOT NULL REFERENCES application_status (code),
    to_status      VARCHAR(32)  NOT NULL REFERENCES application_status (code),
    actor_role     VARCHAR(32)  NOT NULL REFERENCES actor_role (code),

    -- Who acted. No user table yet (candidates/staff arrive later), so this is the
    -- actor's identifier as text for now; it becomes an FK when that table exists.
    actor_user     VARCHAR(255) NOT NULL,

    reason_code    VARCHAR(48)  REFERENCES application_rejection_reason (code),
    note           TEXT,
    changed_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT asc_application_fk
        FOREIGN KEY (application_id) REFERENCES application (id) ON DELETE CASCADE,
    CONSTRAINT asc_no_self_ck CHECK (from_status <> to_status)
);

CREATE INDEX asc_application_ix ON application_status_change (application_id);
CREATE INDEX asc_changed_at_ix  ON application_status_change (changed_at);

COMMENT ON TABLE application_status_change IS 'Audit trail: one row per status transition. Actor, timestamp, structured reason (invariants 5 & 6).';


-- ---------------------------------------------------------------------------
-- The guard: one BEFORE-UPDATE trigger, driven entirely by allowed_transition
-- ---------------------------------------------------------------------------
-- The acting role and user arrive as per-transaction settings the caller sets
--   SET LOCAL app.actor_role = 'SP_COUNCIL';
--   SET LOCAL app.actor_user = 'ana.koleska';
--   SET LOCAL app.transition_reason = 'INSUFFICIENT_GPA';   -- when required
--   SET LOCAL app.transition_note   = '...';                -- optional
-- A transition with no actor set is rejected, so the audit trail can never lack one.
--
-- LIMITATION (noted, cheaply closed later): this guards UPDATEs of status. It does not
-- stop a direct INSERT of an application already in a late state. Applications are
-- created as DRAFT by the service, so this is acceptable for now; a BEFORE INSERT check
-- forcing status='DRAFT' closes it when we want, but would change how rows are seeded.
CREATE OR REPLACE FUNCTION enforce_status_transition()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_role   TEXT := current_setting('app.actor_role', true);
    v_user   TEXT := current_setting('app.actor_user', true);
    v_reason TEXT := NULLIF(current_setting('app.transition_reason', true), '');
    v_note   TEXT := NULLIF(current_setting('app.transition_note', true), '');
    v_requires_reason BOOLEAN;
BEGIN
    -- Not a status change (some other column updated) — nothing to guard.
    IF NEW.status IS NOT DISTINCT FROM OLD.status THEN
        RETURN NEW;
    END IF;

    IF v_role IS NULL OR v_role = '' THEN
        RAISE EXCEPTION
            'status change requires app.actor_role to be set (invariant 6: every change records an actor)'
            USING ERRCODE = 'check_violation';
    END IF;
    IF v_user IS NULL OR v_user = '' THEN
        RAISE EXCEPTION
            'status change requires app.actor_user to be set'
            USING ERRCODE = 'check_violation';
    END IF;

    SELECT at.requires_reason INTO v_requires_reason
      FROM allowed_transition at
     WHERE at.from_status = OLD.status
       AND at.to_status   = NEW.status
       AND at.actor_role  = v_role;

    IF NOT FOUND THEN
        RAISE EXCEPTION
            'illegal transition % -> % for role % (no such edge in allowed_transition)',
            OLD.status, NEW.status, v_role
            USING ERRCODE = 'check_violation';
    END IF;

    IF v_requires_reason AND v_reason IS NULL THEN
        RAISE EXCEPTION
            'transition % -> % requires a structured reason code (invariant 5)',
            OLD.status, NEW.status
            USING ERRCODE = 'check_violation';
    END IF;

    -- A supplied reason must be a known code (FK does the rest on insert below).
    INSERT INTO application_status_change
        (application_id, from_status, to_status, actor_role, actor_user, reason_code, note)
    VALUES
        (NEW.id, OLD.status, NEW.status, v_role, v_user, v_reason, v_note);

    RETURN NEW;
END;
$$;

CREATE TRIGGER application_status_guard
    BEFORE UPDATE OF status ON application
    FOR EACH ROW EXECUTE FUNCTION enforce_status_transition();
