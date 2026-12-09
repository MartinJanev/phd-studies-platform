-- V39__council_powers_to_council.sql
--
-- RC.1. The совет's legal powers go back to the совет.
--
-- V12 copied every SP_COUNCIL edge of the status machine to COORDINATOR, because the
-- professor's specification gives the academic check to the координатор in one place and to
-- the совет in another. The Правилник does not leave that open:
--
--   Art. 11      lists the совет's competences, among them these decisions;
--   Art. 19(2)   the совет decides as a collective body;
--   Art. 23(1)   the совет decides whether prior studies are appropriate     (T5, T6);
--   Art. 27(2)   the совет forms both прелиминарни листи                     (T7, T8, T9);
--   Art. 28(2)-(3) the приговор goes to the совет, whose decision is конечна (T13, T14).
--
-- The Правилник has no координатор. The раководител of Art. 13-14 convenes the совет and
-- signs its acts; they do not decide in its place. A list or an eligibility decision made by
-- one person is therefore not an act of the совет.
--
-- WHAT IS REMOVED: exactly the rows V12 inserted, i.e. every COORDINATOR edge that SP_COUNCIL
-- also holds. That is the mirror of V12's INSERT ... SELECT, so no edge is named twice.
-- T18 (withdrawal on the candidate's behalf, V2) is COORDINATOR's own and is not touched.
--
-- WHAT THE КООРДИНАТОР KEEPS: preparing the assessment (U3/U4/U5 recorded without a status
-- change). Concluding it is the совет's. SecurityConfig narrows the screens to match.
--
-- V12's header predicted this: "Narrowing is then one migration deleting the rows ... plus
-- one line in SecurityConfig". Open question #4 records the outcome.

DELETE FROM allowed_transition coord
 WHERE coord.actor_role = 'COORDINATOR'
   AND EXISTS (SELECT 1
                 FROM allowed_transition council
                WHERE council.actor_role  = 'SP_COUNCIL'
                  AND council.from_status = coord.from_status
                  AND council.to_status   = coord.to_status);
