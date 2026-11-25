-- V32__optimistic_locking.sql
--
-- Invariant 6 (every status change records actor, timestamp and reason) and the decisions
-- built on these rows are legal acts — a silently lost edit is a lost part of the record.
-- Hibernate names every column in every UPDATE, so two edits made from the same starting
-- state overwrite each other without either side knowing: a mentor's feedback against a
-- student's draft save on the same report, or two staff saves on one application (TX.13).
--
-- An optimistic-lock counter, exactly like call.version (V1): the application bumps it on
-- every write through JPA and refuses a write made from a stale copy. Writes outside JPA
-- (fixtures, the seeder, raw SQL) neither use nor need it; the DEFAULT covers their inserts.

ALTER TABLE application            ADD COLUMN version INTEGER NOT NULL DEFAULT 0;
ALTER TABLE doctoral_annual_report ADD COLUMN version INTEGER NOT NULL DEFAULT 0;

COMMENT ON COLUMN application.version            IS 'Optimistic-lock counter (TX.13), as call.version.';
COMMENT ON COLUMN doctoral_annual_report.version IS 'Optimistic-lock counter (TX.13), as call.version.';
