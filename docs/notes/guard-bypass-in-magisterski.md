# Guard bypass in `magisterski`, and why our invariants belong in DDL

**Status:** analysis note. Findings about `reference/magisterski`, recorded to
justify a design decision for this project. Not a bug report against that project.

All line numbers refer to `reference/magisterski` as read on 2026-07-16.
Paths are relative to `reference/magisterski/src/main/java/vp/magisterski/`.

## Summary

`magisterski` has a well-built transition guard and a private funnel that 23
workflow methods route through. It also has one **public** state-mutating method
sitting beside that funnel which does not call the guard, reachable from an HTTP
endpoint with a client-supplied target status. The guard checks deadline,
from→to validity, and per-status role; the bypassing path checks none of the first
two and applies a coarser role test.

The point of this note is not that a specific method is wrong. It is that **a
guard implemented only in application code is a convention, and conventions are
bypassed by adding a method.** Nothing structural prevented it. For our
invariants, DDL constraints make the same class of bypass impossible rather than
merely discouraged.

## The guard

`MasterThesisAggregate.validateStatusChange(User, MasterThesisStatus)` —
`model/magister/MasterThesisAggregate.java:536`.

It performs three checks, in order:

1. **Deadline** (`:537–539`) — throws `IllegalStateException` if
   `masterThesisDueDate != null && LocalDate.now().isAfter(masterThesisDueDate)`.
2. **From→to validity** (`:540–542`) — delegates to the private
   `validateStatusTransition(newStatus)` (`:556`), which consults `this.status`,
   i.e. it genuinely knows the source state.
3. **Actor role** (`:543–545`) — delegates to `checkPermission(user, nextStatus)`
   (`:548`), which allows `isAdmin(user)` or any role in the target status's
   `allowedFor` set, with thesis-specific roles (mentor, coordinator, commission
   member) resolved against this thesis instance.

This is deadline + transition + role, enforced in the domain layer. It is the
right shape and is the precedent worth taking.

## The funnel it protects

`recordStatusChange(MasterThesisStatus, String, User)` — `:509`, **private** —
calls `validateStatusChange(user, status)` at `:514` before mutating
`this.status` at `:516`.

23 workflow methods route through it, covering essentially the whole happy path:
`:138`, `:296`, `:304`, `:311`, `:318`, `:326`, `:333`, `:344`, `:350`, `:362`,
`:373`, `:381`, `:391`, `:399`, `:409`, `:420`, `:431`, `:441`, `:449`, `:460`,
`:470`, `:475`, `:482`.

So the design intent is clear and mostly realized: one private funnel, guarded,
with the mutation not reachable except through it — from those 23 methods.

## The path that skips it

`changeStatus(MasterThesisStatus newStatus, String note, User admin)` — `:158`,
**public**. It does **not** call `validateStatusChange`. Its entire validation is:

```java
// :161-163
if (!isAdmin(admin) && !isLegalAdmin(admin) && !isStudentService(admin)) {
    throw new IllegalStateException("Only student service manager can change thesis status directly");
}
// :164-166
if (note == null) {
    throw new IllegalArgumentException("Note cannot be null");
}
```

It then writes `this.status = toStatus` directly at `:182`.

Relative to the guard, this path:

- **Skips the deadline check entirely.** A thesis past `masterThesisDueDate` can
  be moved. `recordStatusChange` would reject this.
- **Skips the from→to check entirely.** No consultation of `this.status`. The
  target is instead derived by ordinal arithmetic at `:170`:
  `newStatus.findByOrder(newStatus.getOrder() - 1)`. Any status reachable by
  "order minus one" is reachable, regardless of the current state.
- **Applies a coarser role check.** Three fixed roles (`ADMIN`, `LEGAL_ADMIN`,
  `STUDENT_SERVICE`) instead of the target status's own `allowedFor` set. The
  check is not per-transition.

Note also that `findByOrder` (`model/enumerations/MasterThesisStatus.java:162`)
loops `for (int i = 0; i < statuses.length - 1; i++)` — excluding the last
constant — and returns `null` when no match is found. So `:182` can assign `null`
to `status`. That is a consequence of doing this arithmetic outside the guard.

## How it is reached

```
AdminController.changeToPreviousStatus            web/AdminController.java:231-239
  @PostMapping("/to-status/{thesisId}")
  @RequestParam MasterThesisStatus status         <- target is client-supplied
    -> MasterThesisService.changeToStatus         service/MasterThesisService.java:118
    -> MasterThesisServiceImpl.changeToStatus     service/impl/MasterThesisServiceImpl.java:396
       -> processWorkflowAction(...)              service/impl/MasterThesisServiceImpl.java:450
          -> thesis.changeStatus(status, note, user)   :398  <- unguarded method
```

The target status arrives directly as a request parameter and is never checked
against the current state.

The only other gate is URL-level, in `config/AuthConfig.java:55–60`:
`/admin/**` requires one of `PROFESSOR`, `ARCHIVE`, `LEGAL_ADMIN`, `ADMIN`. This
cannot express "may perform this transition from this state," so it does not
substitute for the guard.

Worth recording: the two layers disagree about who may do this. The URL gate
admits `PROFESSOR` and `ARCHIVE` (both rejected by `changeStatus`), and excludes
`STUDENT_SERVICE` (which `changeStatus` explicitly allows, and whose name is in
its error message). Neither layer alone states the real rule, and their
intersection is stated nowhere.

## Why the UI hides this

`shouldDisplay(User, MasterThesisStatus)` (`:661`) calls `validateStatusChange`
inside a `try/catch` and returns `false` on any exception. It is used throughout
`resources/templates/fragment/workflows/workflows.html` (lines 13, 29, 46, 63,
80, 97, 114, 131, 147, 164, …) to decide whether to render each workflow button.

So the guard doubles as button-visibility logic. Buttons the guard would reject
are not drawn — which means **the bypass is invisible from the UI while remaining
fully reachable over HTTP**, since `POST /admin/to-status/{thesisId}` does not go
through `validateStatusChange` at all. A guard used for rendering is not a guard
on the request.

## Why this argues for DDL enforcement

The bypass did not require anyone to disable, weaken, or argue with the guard. It
required **adding a public method next to it**. In application-code enforcement,
the guard's authority comes from every write path choosing to call it. That
property is invisible in a diff — `changeStatus` looks locally reasonable, has its
own role check, and its own error message. Nothing in the type system, the
compiler, or the database objects to a new mutator that skips validation.

The database is the one layer no code path can route around. A constraint applies
to `INSERT`s and `UPDATE`s from a guarded funnel, an unguarded convenience method,
a scheduled job, a repair script, or `psql` — equally, without cooperation. That
is the structural difference: a guard can be *not called*; a constraint cannot be
*not enforced*.

Mapped onto our invariants (see `CLAUDE.md`):

| Invariant | Application-code failure mode | DDL enforcement |
|---|---|---|
| Deadlines are hard | Exactly this: a second path that skips the date check | `CHECK` against the window on the `Call`; reject writes outside it |
| Anonymization | A list query joins identity and nobody notices | `UNIQUE` on `applicationCode`; identity mapping in a separate, separately-grantable relation |
| Mentor capacity | Two concurrent accepts both pass an in-memory count check | Constraint/exclusion enforcing accepted-count ≤ slots; concurrency handled by the DB, not by hope |
| Final list immutability | Any new method can `UPDATE` a published row | Trigger/rule rejecting mutation of a published list outside the audited procedure |
| Structured rejection reasons | Free-text `note` fills with prose; `magisterski`'s `MasterThesisStatusChange.note` is exactly this | `reason_code` as a FK to a reason table, `NOT NULL` on `INELIGIBLE` |
| Full audit trail | A path forgets to append a status-change row | Audit row written by trigger; actor/timestamp/reason `NOT NULL` |

This is also why our transition guard must be a **single unbypassable funnel**
with no public mutator beside it — `magisterski` shows the funnel design is sound
and that one sibling method is enough to defeat it — and why the guard is the
*second* line of defence rather than the only one. Our stated rule stands: enforce
in the domain layer, and additionally in DDL wherever the rule can be expressed
there.

## Do not read as precedent

- `service/impl/MasterThesisStatusChangeServiceImpl.java` is ~90% commented-out
  code; its one live method
  (`approveAllStatusesThatIsNotApprovedMoreThanFiveDays`) is a stub whose branches
  are both `//TODO`.
- The `service/transition` registry is a **post-transition notification
  dispatcher**, not a guard: `canHandle(to)` sees only the target status,
  `handle(...)` returns `void`, and its sole call site
  (`MasterThesisServiceImpl.sendNotification`, `:460–464`) runs after
  `action.accept(thesis)` (`:454`) and `repository.save(thesis)` (`:456`). It
  cannot veto anything. Reuse it for side effects only.
