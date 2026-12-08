# Application status machine — the transition map

**Status: BUILT (`V2__status_machine_audit_and_guard.sql`), on reversible defaults.**
D1–D6 below were resolved with the most logical option for each and marked as *reversible
defaults*, not settled law — the professor may still change several (see
[`open-regulatory-questions.md`](open-regulatory-questions.md)). This is cheap on purpose:
the edges are ROWS in `allowed_transition`, so a correction is a later migration that
INSERTs/DELETEs a row, never a logic rewrite. Verified: 13/13 SQL assertions in
`src/test/resources/db/V2_transition_tests.sql` on real PostgreSQL 17.

> The six questions these decisions answered, in their original open form, are kept in
> [`background/transition-map-open-questions.md`](background/transition-map-open-questions.md).
> Read them only if you need to know what the alternatives were before we chose.

## Decisions taken (with reversal cost)

- **D1 — INELIGIBLE is appealable** (edge T12 present). Reverse: `DELETE` one row.
- **D2 — appeal outcomes route back through PRELIMINARY_*** so DOCTORAL_BOARD authors
  every FINAL_* (Art. 29(2)). Reverse: repoint T13/T14.
- **D3 — WITHDRAWN** from every non-terminal state, by CANDIDATE or COORDINATOR; not
  from ENROLLED. Reverse: add/remove generated rows.
- **D4 — legal acts are SP_COUNCIL**, Coordinator stays operational (Art. 23(1)).
  Reverse: change `actor_role` on the affected rows.
  **Applied again since V39.** `V12__coordinator_academic_review.sql` had copied every
  `SP_COUNCIL` edge to `COORDINATOR`, because the spec never settled who performs the
  academic check. The Правилник does settle it (Art. 11, 19(2), 23(1), 27(2), 28(2)–(3)), so
  `V39__council_powers_to_council.sql` deleted those copies (RC.1). Both moves cost exactly
  what this line predicted: rows in `allowed_transition`.
- **D5 — ELIGIBLE_WITH_EXCEPTION stays an outcome, not a status** — lands on the
  eligibility table in V4, no V2 state.
- **D6 — actor reaches the trigger** via `SET LOCAL app.actor_role` / `app.actor_user`;
  no actor set ⇒ the transition is rejected, so the audit actor is never null.

## What V2 built

Three tables + one trigger, so the state machine is enforced by the **database**, not just
the service (the argument in
[`background/guard-bypass-in-magisterski.md`](background/guard-bypass-in-magisterski.md)):

- `allowed_transition (from_status, to_status, actor_role)` — the edges below, as data.
- `application_status_change (application_id, from_status, to_status, actor, changed_at,
  reason_code, note)` — one audit row per transition (invariant 6).
- `application_rejection_reason` — the structured reason codes (invariant 5), FK'd from
  the audit row; free text alone is forbidden.
- A `BEFORE UPDATE OF status` trigger on `application` that (a) rejects any move not in
  `allowed_transition` for the acting role, and (b) writes the audit row. The single
  unbypassable funnel.

V10 and V12 have added rows to `allowed_transition` since; V39 removed V12's again.

## The 14 states

`DRAFT, SUBMITTED, UNDER_ADMINISTRATIVE_REVIEW, UNDER_ACADEMIC_REVIEW, ELIGIBLE,
INELIGIBLE, RANKED, PRELIMINARY_ACCEPTED, PRELIMINARY_REJECTED, APPEAL_SUBMITTED,
FINAL_ACCEPTED, FINAL_REJECTED, ENROLLED, WITHDRAWN`

Terminal (no outgoing edge): **ENROLLED, FINAL_REJECTED, WITHDRAWN**.

## Actors

| In this map | Spec / Правилник | Does |
|---|---|---|
| `CANDIDATE` | Кандидат | submit, appeal, confirm enrollment |
| `ADMIN_OFFICE` | Административна служба | completeness check |
| `COORDINATOR` | Координатор на студиска програма | operational: creates/configures the конкурс; may prepare (save) an academic assessment, never conclude it |
| `SP_COUNCIL` | Совет на студиска програма | the legal acts: eligibility, ranking, preliminary list, appeal decision (Art. 23(1), 27(2), 28) |
| `DOCTORAL_BOARD` | Стручен совет за докторски студии | determines the final list (Art. 29(2)) |
| `DEAN` | Декан/директор | signs the договор (Art. 32(2)); no transition, like `MENTOR` (V42) |
| `SYSTEM_ADMIN` | Систем администратор | **any** transition, including backwards moves no regulation provides for (V10). For demos and unblocking development; audited like every other role. Leaving `FINAL_*` or `ENROLLED` needs a written reason in the audit note (V49, Art. 28(3), 29(3)) |

> **`COORDINATOR` is operational again.** V12 had granted it the academic-review and list
> transitions as well as `SP_COUNCIL`, because the professor's spec contradicts itself. The
> Правилник makes them acts of the совет and has no координатор, so V39 took them back
> (RC.1). The координатор may still *save* an assessment, which changes no status.

`Mentor` and `WebsiteAdministrator` drive no status transition — mentor consent is recorded
on `mentor_consent` (V3) and *gates* the council's and board's moves rather than being a
move itself, and the website administrator is not implemented at all.

## The transition map

Guard = a precondition the trigger (or an existing V1 constraint) enforces beyond
"is this edge legal for this role".

| # | From | To | Actor | Guard | Basis |
|---|---|---|---|---|---|
| T1 | DRAFT | SUBMITTED | CANDIDATE | submission window; шифра/код assigned | Art. 25; spec ph2 |
| T2 | SUBMITTED | UNDER_ADMINISTRATIVE_REVIEW | ADMIN_OFFICE | — | spec ph3.1 |
| T3 | UNDER_ADMINISTRATIVE_REVIEW | UNDER_ACADEMIC_REVIEW | ADMIN_OFFICE | documents complete | spec ph3.1→3.2 |
| T4 | UNDER_ADMINISTRATIVE_REVIEW | INELIGIBLE | ADMIN_OFFICE | reason = `INCOMPLETE_DOCUMENTS` | invariant 5 |
| T5 | UNDER_ACADEMIC_REVIEW | ELIGIBLE | SP_COUNCIL | U1–U5 met (U4 is a human decision) | Art. 23(1); spec ph3.2 |
| T6 | UNDER_ACADEMIC_REVIEW | INELIGIBLE | SP_COUNCIL | reason ∈ {`INSUFFICIENT_ECTS`, `INSUFFICIENT_GPA`, `NO_ENGLISH_PROOF`, `PRIOR_STUDIES_NOT_APPROPRIATE`, `ADDITIONAL_CONDITIONS_UNMET`, `NO_MENTOR_CAPACITY`} | invariant 5; spec reasons list |
| T7 | ELIGIBLE | RANKED | SP_COUNCIL | — | spec ph3.3 |
| T8 | RANKED | PRELIMINARY_ACCEPTED | SP_COUNCIL | accepted count ≤ `available_slots` (+ mentor capacity, V3) | Art. 20(3), 27(2); spec ph4 |
| T9 | RANKED | PRELIMINARY_REJECTED | SP_COUNCIL | — | Art. 27(2); spec ph4 |
| T10 | PRELIMINARY_ACCEPTED | FINAL_ACCEPTED | DOCTORAL_BOARD | — | Art. 29(2) |
| T11 | PRELIMINARY_REJECTED | APPEAL_SUBMITTED | CANDIDATE | appeal window | Art. 28(1) |
| T12 | INELIGIBLE | APPEAL_SUBMITTED | CANDIDATE | appeal window | Art. 28(1) — see D1 |
| T13 | APPEAL_SUBMITTED | PRELIMINARY_ACCEPTED | SP_COUNCIL | appeal upheld | Art. 28(2)(3) |
| T14 | APPEAL_SUBMITTED | PRELIMINARY_REJECTED | SP_COUNCIL | appeal dismissed | Art. 28(2)(3) |
| T15 | PRELIMINARY_REJECTED | FINAL_REJECTED | DOCTORAL_BOARD | appeals exhausted | Art. 29 |
| T16 | INELIGIBLE | FINAL_REJECTED | DOCTORAL_BOARD | appeals exhausted | Art. 29 |
| T17 | FINAL_ACCEPTED | ENROLLED | CANDIDATE | enrollment window; StudyContract generated | Art. 32; spec ph7 |
| T18 | (many) | WITHDRAWN | CANDIDATE or COORDINATOR | — | see D3 |

**T18 source states:** DRAFT, SUBMITTED, UNDER_ADMINISTRATIVE_REVIEW, UNDER_ACADEMIC_REVIEW,
ELIGIBLE, INELIGIBLE, RANKED, PRELIMINARY_ACCEPTED, PRELIMINARY_REJECTED, APPEAL_SUBMITTED,
FINAL_ACCEPTED. **Not** from ENROLLED (a student-side matter, out of admissions scope) or
the terminal states.

## Design choice worth seeing: the Board authors every FINAL_* state

T13/T14 route an appeal outcome **back** to PRELIMINARY_ACCEPTED / PRELIMINARY_REJECTED
rather than straight to FINAL_*. That is deliberate: Art. 29(2) makes the **Стручен совет**
the body that determines the final list, so FINAL_ACCEPTED and FINAL_REJECTED are authored
**only** by `DOCTORAL_BOARD` (T10, T15, T16). The council decides the appeal; the Board
still finalises. Cleaner invariant, and it matches the article. The alternative — letting
the appeal decision write FINAL_* directly — is a simpler graph, but then two different
bodies can author a final outcome. **See D2.**
