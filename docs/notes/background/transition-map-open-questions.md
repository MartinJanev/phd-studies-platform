# Background — the six status-machine questions, as originally posed

**This is settled history. Nothing here is an open question any more.**

Before `V2__status_machine_audit_and_guard.sql` was written, these six decisions (D1–D6)
were put to the team and the professor as genuinely open. Each was then resolved with the
most logical reading and recorded as a *reversible default* — the resolved forms, with
their reversal costs, are at the top of
[`../transition-map.md`](../transition-map.md).

They are kept here for one reason: **when a reversible default is eventually reversed, you
want to know what the alternative was and why it lost.** That reasoning is not recoverable
from the one-line summary in the live file.

Four of the six are still, strictly, only *defaults* — D1, D2, D3 and D4 all await the
professor. D4 has in fact been partly reversed already, by V12.

---

## D1 — Is INELIGIBLE appealable, or only PRELIMINARY_REJECTED?

This is open question #2 in [`../open-regulatory-questions.md`](../open-regulatory-questions.md).
Art. 28(1) grants appeal on *"листата"* (singular) but Art. 27(2) defines two lists. If only
the rejected-from-ranking list is appealable, **T12 disappears** and T16 becomes the only
exit for INELIGIBLE.

**Lean recorded at the time:** both are appealable — an ineligibility finding is exactly
what a candidate would contest. But this is a legal reading, not a developer's to make.

**Resolved as:** appealable (T12 present). ⚠️ Since then `V8__appeals.sql` has hardened this
into a CHECK constraint, so reversing it now costs a migration as well as the edge row.

## D2 — Appeal outcome routing

Back through PRELIMINARY_* so the Board authors all FINAL_*, or does the appeal decision
write FINAL_* directly?

**Resolved as:** back through PRELIMINARY_*. The rationale is preserved in the live file
under *"the Board authors every FINAL_* state"*.

## D3 — WITHDRAWN sources

Confirm the source-state list. Specifically: can a FINAL_ACCEPTED candidate withdraw before
enrolling (the lean was yes)? Can withdrawal be performed by staff (COORDINATOR) or only
self-service by the CANDIDATE?

**Resolved as:** every non-terminal state, by CANDIDATE or COORDINATOR, not from ENROLLED.

## D4 — Coordinator vs Council on the academic review

The spec blurs this: it lists the *Coordinator* checking prior-study appropriateness and
просек, and the *Council* doing academic review + ranking. The Правилник (Art. 23(1)) makes
appropriateness a **Council** decision. All the legal transitions (T5–T9, T13–T14) were
assigned to `SP_COUNCIL`, leaving the Coordinator operational.

**Resolved as:** SP_COUNCIL only — and then **partly reversed by V12**, which granted the
academic-review transitions to `COORDINATOR` as well. The contradiction turned out to be
in the source document rather than in our reading of it, so both roles are now permitted
deliberately. This is the worked example of a reversible default actually being reversed,
and it cost exactly what was predicted: rows in `allowed_transition`.

## D5 — ELIGIBLE_WITH_EXCEPTION

The eligibility *rules* have three outcomes, but the status machine has only
ELIGIBLE/INELIGIBLE. The proposal was to keep ELIGIBLE_WITH_EXCEPTION as an **outcome on the
eligibility-evaluation table** (V4) rather than a status — the Art. 21 7.50 exception
qualifies *how* someone is eligible and does not need its own state.

**Resolved as:** proposed reading accepted. Also recorded as a settled finding in
`../open-regulatory-questions.md`.

## D6 — How the actor reaches the trigger

To enforce "role X may do transition Y" in the database, the trigger needs to know who is
acting. The plan was a per-transaction variable (`SET LOCAL app.actor_role`, plus an actor
user) that the trigger reads, with a transition lacking an actor rejected outright — which
keeps the audit trail's actor `NOT NULL`.

**Resolved as:** implemented exactly as proposed.
