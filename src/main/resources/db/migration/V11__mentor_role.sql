-- V11__mentor_role.sql
--
-- The mentor as an ACTOR, not only as data.
--
-- The professor's specification lists Ментор among the main actors and gives it two use
-- cases: "Давање согласност за менторство" and "Преглед на кандидати за менторство".
-- Art. 31 of the Правилник is explicit that the MENTOR signs the initial consent when a
-- candidate applies and the final consent after admission.
--
-- Until now the mentor existed only as rows (mentor, call_study_program_mentor,
-- mentor_consent) with the capacity and consent rules enforced — but with no role, so no
-- mentor could log in and record their own consent. Someone else had to enter it on their
-- behalf, which contradicts "the mentor signs".
--
-- The mentor performs no status transition: consent is recorded on mentor_consent, and it
-- is the council/board transitions that later depend on it. So this migration adds the
-- role for authentication and screens, and deliberately adds NO allowed_transition rows
-- beyond withdrawal-free — a mentor cannot move an application by themselves.

INSERT INTO actor_role (code, description) VALUES
    ('MENTOR', 'Ментор — grants initial and final consent to supervise (Art. 31); reviews candidates who proposed them');

-- Link a user account to the mentor they are, mirroring how a CANDIDATE account links to
-- its candidate record.
ALTER TABLE app_user
    ADD COLUMN mentor_id BIGINT;

ALTER TABLE app_user
    ADD CONSTRAINT app_user_mentor_fk
        FOREIGN KEY (mentor_id) REFERENCES mentor (id) ON DELETE RESTRICT,
    ADD CONSTRAINT app_user_mentor_uq UNIQUE (mentor_id),
    -- A MENTOR account is linked to its mentor record; other roles are not.
    ADD CONSTRAINT app_user_mentor_link_ck
        CHECK ((role = 'MENTOR') = (mentor_id IS NOT NULL));

COMMENT ON COLUMN app_user.mentor_id IS
    'Set exactly when role = MENTOR: the mentor this account acts as (Art. 31 consent).';
