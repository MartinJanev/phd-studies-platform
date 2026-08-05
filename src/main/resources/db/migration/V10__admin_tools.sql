-- V10__admin_tools.sql
--
-- Two capabilities for demonstrating and administering the system. Both are for a single
-- privileged account; nothing changes for ordinary users.
--
-- ============================================================================
-- 1. can_act_as_any_role — switch which role you are acting as, from the UI
-- ============================================================================
-- WHY: walking the procedure end to end (candidate submits → administrative office
-- reviews → council evaluates and ranks → board publishes → candidate enrols) otherwise
-- needs five separate logins. For demonstrating the system, or checking each screen
-- works, that is painful.
--
-- WHAT IT IS NOT: not a way around the rules. Whichever role you switch to, the guard
-- still decides whether the move is legal FOR THAT ROLE — switching to ADMIN_OFFICE
-- grants exactly the administrative office's transitions and no others. A demo
-- walkthrough therefore exercises the same code paths, and produces the same audit trail,
-- as five real people doing the work.
--
-- ============================================================================
-- 2. SYSTEM_ADMIN — a role that may perform ANY status transition
-- ============================================================================
-- WHY, concretely: to re-run a demo you need to put an application BACK to an earlier
-- state ("reset this to DRAFT so I can show submission again"). No ordinary role can do
-- that, because the regulations have no such move — quite rightly.
--
-- HOW, and why it does not weaken the design: the legal transitions are DATA in
-- allowed_transition, never logic inside the trigger. "May do anything" is therefore
-- expressed the way every other permission is — as rows — rather than as a hole in the
-- guard. The guard is untouched: SYSTEM_ADMIN must still identify itself, and every
-- change it makes still writes an audit row naming it, so an override is always visible
-- as an override. Verified: with these rows in place, a CANDIDATE attempting the
-- administrative office's move, an ADMIN_OFFICE attempting an illegal jump, and any
-- actor-less change are all still rejected exactly as before.
--
-- NOTE it is god mode over TRANSITIONS ONLY. The other regulatory guards still apply to
-- SYSTEM_ADMIN as well: mentor capacity (V3), the submission window and code
-- immutability (V1), document completeness (V5), published-list immutability (V7, which
-- has its own explicit app.admin_override), appeal finality (V8), and every CHECK,
-- UNIQUE and FOREIGN KEY. That is deliberate — those encode the Правилник itself.
--
-- SECURITY: both are privilege escalation. The flag is off by default and SYSTEM_ADMIN is
-- intended for a single break-glass/demo account. In a real deployment FINKI staff
-- authenticate through CAS with their own single role and no account carries either.


ALTER TABLE app_user
    ADD COLUMN can_act_as_any_role BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN app_user.can_act_as_any_role IS
    'Demo/administration only: the account may switch which role it acts as. app_user.role stays its default.';


INSERT INTO actor_role (code, description) VALUES
    ('SYSTEM_ADMIN', 'Систем администратор — may perform any transition; for administration and demos');

-- Every ordered pair of distinct statuses, for SYSTEM_ADMIN only.
-- requires_reason stays FALSE so an administrator is never blocked mid-repair; a reason is
-- still recorded whenever one is supplied.
INSERT INTO allowed_transition (from_status, to_status, actor_role, requires_reason)
SELECT f.code, t.code, 'SYSTEM_ADMIN', FALSE
FROM application_status f
CROSS JOIN application_status t
WHERE f.code <> t.code;
