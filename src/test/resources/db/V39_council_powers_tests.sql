-- Tests for V39__council_powers_to_council.sql (RC.1). Run by SqlScriptTest on a fresh,
-- fully migrated database.
--
-- Art. 11, 23(1), 27(2), 28(2)-(3): the academic check, the прелиминарни листи and the
-- приговор are decided by the совет. No other role but the administrator holds those edges.

-- ---------------------------------------------------------------- the совет's edges are its own
SELECT CASE WHEN count(*) = 0
            THEN 'PASS   no COORDINATOR row duplicates an SP_COUNCIL edge (T5-T9, T13, T14)'
            ELSE 'FAIL   COORDINATOR still holds ' || count(*) || ' of the совет''s edges' END
  FROM allowed_transition coord
  JOIN allowed_transition council
    ON council.from_status = coord.from_status AND council.to_status = coord.to_status
 WHERE coord.actor_role = 'COORDINATOR' AND council.actor_role = 'SP_COUNCIL';

SELECT CASE WHEN count(*) = 7
            THEN 'PASS   SP_COUNCIL keeps its seven edges'
            ELSE 'FAIL   SP_COUNCIL has ' || count(*) || ' edges, expected 7' END
  FROM allowed_transition WHERE actor_role = 'SP_COUNCIL';

SELECT CASE WHEN count(*) = 0
            THEN 'PASS   only the совет (and SYSTEM_ADMIN) may move a candidature to ELIGIBLE, RANKED or a preliminary outcome'
            ELSE 'FAIL   ' || string_agg(actor_role || ':' || to_status, ', ') END
  FROM allowed_transition
 WHERE to_status IN ('ELIGIBLE', 'RANKED', 'PRELIMINARY_ACCEPTED', 'PRELIMINARY_REJECTED')
   AND actor_role NOT IN ('SP_COUNCIL', 'SYSTEM_ADMIN');

-- INELIGIBLE is left out above on purpose: the служба reaches it at the administrative gate
-- (T4, Art. 25), a different act from the совет's academic finding (T6).

-- ---------------------------------------------------------------- what the координатор keeps
SELECT CASE WHEN count(*) > 0
            THEN 'PASS   COORDINATOR keeps T18, withdrawal on the candidate''s behalf'
            ELSE 'FAIL   V39 removed COORDINATOR''s own withdrawal edges' END
  FROM allowed_transition WHERE actor_role = 'COORDINATOR' AND to_status = 'WITHDRAWN';
