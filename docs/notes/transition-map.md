# Application status machine — the transition map

**Status: BUILT (V2__status_machine_audit_and_guard.sql), on reversible defaults.**
D1–D6 below were resolved with the most logical option for each and marked as
*reversible defaults*, not settled law — the professor may still change several
(see `open-regulatory-questions.md`). This is cheap on purpose: the edges are ROWS in
`allowed_transition`, so a correction is a later migration that INSERTs/DELETEs a row,
never a logic rewrite. Verified: 13/13 SQL assertions in
`src/test/resources/db/V2_transition_tests.sql` on real PostgreSQL 17.

## Decisions taken (with reversal cost)

- **D1 — INELIGIBLE is appealable** (edge T12 present). Reverse: `DELETE` one row.
- **D2 — appeal outcomes route back through PRELIMINARY_*** so DOCTORAL_BOARD authors
  every FINAL_* (Art. 29(2)). Reverse: repoint T13/T14.
- **D3 — WITHDRAWN** from every non-terminal state, by CANDIDATE or COORDINATOR; not
  from ENROLLED. Reverse: add/remove generated rows.
- **D4 — legal acts are SP_COUNCIL**, Coordinator stays operational (Art. 23(1)).
  Reverse: change `actor_role` on the affected rows.
  ⚠️ **Already partly reversed.** `V12__coordinator_academic_review.sql` also granted the
  academic-review transitions to `COORDINATOR`, so both roles now hold them. That was not a
  correction of D4 but an acknowledgement that the spec never settled the question — the
  reversal cost predicted here (rows in `allowed_transition`) is exactly what it cost.
- **D5 — ELIGIBLE_WITH_EXCEPTION stays an outcome, not a status** — lands on the
  eligibility table in V4, no V2 state.
- **D6 — actor reaches the trigger** via `SET LOCAL app.actor_role` / `app.actor_user`;
  no actor set ⇒ the transition is rejected, so the audit actor is never null.

The original draft (edges, actors, guards, and the open questions behind D1–D6) follows.

---

## Original draft (for context)

This is the map reviewed before writing the V2 DDL. Sources: CLAUDE.md (status machine +
actors), the professor's spec (workflow phases + per-actor use cases), and the Правилник
articles cited per row.

## What V2 built

*(Written before V2 existed, in the future tense. It has since been built exactly as
described, and V10 and V12 have added rows to `allowed_transition` since.)*

Three tables + one trigger, so the state machine is enforced by the **database**, not
just the service (the argument in `guard-bypass-in-magisterski.md`):

- `allowed_transition (from_status, to_status, actor_role)` — the edges below, as data.
- `application_status_change (application_id, from_status, to_status, actor, changed_at,
  reason_code, note)` — one audit row per transition (invariant 6).
- `application_rejection_reason` — the structured reason codes (invariant 5), FK'd from
  the audit row; free text alone is forbidden.
- A `BEFORE UPDATE OF status` trigger on `application` that (a) rejects any move not in
  `allowed_transition` for the acting role, and (b) writes the audit row. The single
  unbypassable funnel.

## The 14 states (from CLAUDE.md)

`DRAFT, SUBMITTED, UNDER_ADMINISTRATIVE_REVIEW, UNDER_ACADEMIC_REVIEW, ELIGIBLE,
INELIGIBLE, RANKED, PRELIMINARY_ACCEPTED, PRELIMINARY_REJECTED, APPEAL_SUBMITTED,
FINAL_ACCEPTED, FINAL_REJECTED, ENROLLED, WITHDRAWN`

Terminal (no outgoing edge except none): **ENROLLED, FINAL_REJECTED, WITHDRAWN**.

## Actors (mapped from spec → CLAUDE.md)

| In this map | Spec / Правилник | Does |
|---|---|---|
| `CANDIDATE` | Кандидат | submit, appeal, confirm enrollment |
| `ADMIN_OFFICE` | Административна служба | completeness check |
| `COORDINATOR` | Координатор на студиска програма | operational: creates/configures the конкурс, prepares lists (not the legal decisions) |
| `SP_COUNCIL` | Совет на студиска програма | the legal acts: eligibility, ranking, preliminary list, appeal decision (Art 23(1), 27(2), 28) |
| `DOCTORAL_BOARD` | Стручен совет за докторски студии | determines the final list (Art 29(2)) |

> ⚠️ **Two rows above have since been widened — this table is the original D4 reading.**
>
> - **`COORDINATOR` is no longer operational-only.** `V12__coordinator_academic_review.sql`
>   grants it the academic-review transitions **as well as** `SP_COUNCIL`, because the
>   professor's spec contradicts itself about who performs them. Both are permitted on
>   purpose — see CLAUDE.md, *Deliberate ambiguities*. D4 below is therefore no longer
>   applied as written.
> - **`SYSTEM_ADMIN` does drive transitions.** `V10__admin_tools.sql` added it as an
>   unrestricted role that may perform **any** transition, including moves backwards that no
>   regulation provides for. It exists for demos and for unblocking development, and it is
>   audited exactly like every other role.

`Mentor` and `WebsiteAdministrator` still drive no status transition — mentor consent is
recorded on `mentor_consent` (V3) and gates the council's and board's moves rather than
being a move itself, and the website administrator is not implemented at all.

## The transition map

Guard = a precondition the trigger (or an existing V1 constraint) enforces beyond
"is this edge legal for this role".

| # | From | To | Actor | Guard | Basis |
|---|---|---|---|---|---|
| T1 | DRAFT | SUBMITTED | CANDIDATE | submission window; шифра/код assigned | Art 25; spec ph2 (already partly in V1's submission trigger) |
| T2 | SUBMITTED | UNDER_ADMINISTRATIVE_REVIEW | ADMIN_OFFICE | — | spec ph3.1 |
| T3 | UNDER_ADMINISTRATIVE_REVIEW | UNDER_ACADEMIC_REVIEW | ADMIN_OFFICE | documents complete | spec ph3.1→3.2 |
| T4 | UNDER_ADMINISTRATIVE_REVIEW | INELIGIBLE | ADMIN_OFFICE | reason = `INCOMPLETE_DOCUMENTS` | invariant 5 |
| T5 | UNDER_ACADEMIC_REVIEW | ELIGIBLE | SP_COUNCIL | U1–U5 met (U4 is a human decision) | Art 23(1); spec ph3.2 |
| T6 | UNDER_ACADEMIC_REVIEW | INELIGIBLE | SP_COUNCIL | reason ∈ {`INSUFFICIENT_ECTS`, `INSUFFICIENT_GPA`, `NO_ENGLISH_PROOF`, `PRIOR_STUDIES_NOT_APPROPRIATE`, `ADDITIONAL_CONDITIONS_UNMET`, `NO_MENTOR_CAPACITY`} | invariant 5; spec reasons list |
| T7 | ELIGIBLE | RANKED | SP_COUNCIL | — | spec ph3.3 |
| T8 | RANKED | PRELIMINARY_ACCEPTED | SP_COUNCIL | accepted count ≤ `available_slots` (+ mentor capacity, V3) | Art 20(3), 27(2); spec ph4 |
| T9 | RANKED | PRELIMINARY_REJECTED | SP_COUNCIL | — | Art 27(2); spec ph4 |
| T10 | PRELIMINARY_ACCEPTED | FINAL_ACCEPTED | DOCTORAL_BOARD | — | Art 29(2) |
| T11 | PRELIMINARY_REJECTED | APPEAL_SUBMITTED | CANDIDATE | appeal window | Art 28(1) |
| T12 | INELIGIBLE | APPEAL_SUBMITTED | CANDIDATE | appeal window | Art 28(1) — **only if the ineligibility list is appealable; see D1** |
| T13 | APPEAL_SUBMITTED | PRELIMINARY_ACCEPTED | SP_COUNCIL | appeal upheld | Art 28(2)(3) |
| T14 | APPEAL_SUBMITTED | PRELIMINARY_REJECTED | SP_COUNCIL | appeal dismissed | Art 28(2)(3) |
| T15 | PRELIMINARY_REJECTED | FINAL_REJECTED | DOCTORAL_BOARD | appeals exhausted | Art 29 |
| T16 | INELIGIBLE | FINAL_REJECTED | DOCTORAL_BOARD | appeals exhausted | Art 29 |
| T17 | FINAL_ACCEPTED | ENROLLED | CANDIDATE | enrollment window; StudyContract generated | Art 32; spec ph7 |
| T18 | (many) | WITHDRAWN | CANDIDATE or COORDINATOR | — | see D3 |

**T18 source states (proposed):** DRAFT, SUBMITTED, UNDER_ADMINISTRATIVE_REVIEW,
UNDER_ACADEMIC_REVIEW, ELIGIBLE, INELIGIBLE, RANKED, PRELIMINARY_ACCEPTED,
PRELIMINARY_REJECTED, APPEAL_SUBMITTED, FINAL_ACCEPTED. **Not** from ENROLLED (that's a
student-side matter, out of admissions scope) or the terminal states.

## Design choice worth seeing: the Board authors every FINAL_* state

Note T13/T14 route an appeal outcome **back** to PRELIMINARY_ACCEPTED / PRELIMINARY_REJECTED
rather than straight to FINAL_*. That's deliberate: Art 29(2) makes the **Стручен совет**
the body that determines the final list, so FINAL_ACCEPTED and FINAL_REJECTED are authored
**only** by `DOCTORAL_BOARD` (T10, T15, T16). The council decides the appeal; the Board
still finalises. Cleaner invariant, and it matches the article. Alternative would be to let
the appeal decision write FINAL_* directly — simpler graph, but then two different bodies
can author a final outcome. **See D2.**

## Decisions I need from you (or the professor)

- **D1 — Is INELIGIBLE appealable, or only PRELIMINARY_REJECTED?** This is open question #2
  in `open-regulatory-questions.md`. Art 28(1) grants appeal on *"листата"* (singular) but
  Art 27(2) defines two lists. If only the rejected-from-ranking list is appealable, **T12
  disappears** and T16 becomes the only exit for INELIGIBLE. My lean: both are appealable
  (an ineligibility finding is exactly what a candidate would contest), but this is a legal
  reading, not mine to make.

- **D2 — Appeal outcome routing.** Back through PRELIMINARY_* so the Board authors all
  FINAL_* (recommended, above), or appeal decision writes FINAL_* directly?

- **D3 — WITHDRAWN sources.** Confirm the list above. Specifically: can a FINAL_ACCEPTED
  candidate withdraw before enrolling (I say yes)? Can withdrawal be done by staff
  (COORDINATOR) or only self-service by the CANDIDATE?

- **D4 — Coordinator vs Council on the academic review.** The spec blurs this: it lists the
  *Coordinator* checking prior-study appropriateness/GPA, and the *Council* doing academic
  review + ranking. The Правилник (Art 23(1)) makes appropriateness a **Council** decision.
  I assigned all the legal transitions (T5–T9, T13–T14) to `SP_COUNCIL` and left the
  Coordinator operational. Confirm, or split some edges to `COORDINATOR`.

- **D5 — ELIGIBLE_WITH_EXCEPTION.** The eligibility *rules* have three outcomes, but the
  status machine has only ELIGIBLE/INELIGIBLE. I propose keeping ELIGIBLE_WITH_EXCEPTION as
  an **outcome on the eligibility-evaluation table** (V4), not a status — the Art 21 7.50
  exception qualifies *how* someone is eligible, and doesn't need its own state. Confirm.

- **D6 — How the actor reaches the trigger.** To enforce "role X may do transition Y" in the
  database, the trigger needs to know who is acting. Plan: the service sets a per-transaction
  variable (`SET LOCAL app.actor_role = '...'`, and an actor user id) that the trigger reads;
  a transition with no actor set is rejected. This keeps the audit trail's actor `NOT NULL`.
  Flag if you'd rather the actor be passed some other way.
