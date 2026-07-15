# Where we are / what's next

Last updated 2026-07-16. Living doc — update or delete as it goes stale.

## Done

**Groundwork.** `CLAUDE.md` now records the stack and conventions read out of
`reference/`, split into **Findings** (what the reference repos do) and **Decisions**
(what we do). The load-bearing ones:

- We own a **standalone database** — no access to FINKI's, our own schema and Flyway
  migrations. `common-model` is a modelling reference only.
- Migrations are plain sequential: `V1__`, `V2__` (not common-model's `V1_<n>__`).
- Layered packages like `magisterski`; PhD owns its own tables; work directly on `main`.
- Testing: JUnit 5 + Spring Boot Test. Mandatory coverage of every eligibility rule,
  every transition incl. rejection paths, every DB constraint.

**Two analysis notes** in `docs/notes/`:
- `guard-bypass-in-magisterski.md` — why an app-layer guard alone is not enough
  (magisterski has a good guard and one public method beside it that skips it).
- `open-regulatory-questions.md` — four ambiguities for the professor.

**The schema.** `V1__initial_schema.sql` — six tables: `study_program`, `call`,
`call_study_program`, `candidate`, `application`, `prior_education`. Article-cited
throughout. Verified against real PostgreSQL 17: **40 constraint assertions, 0 failures**
(`src/test/resources/db/V1_constraint_tests.sql`).

Two tables beyond the four asked for, both forced by the Правилник: `call_study_program`
(FINKI has two programmes under one UKIM конкурс) and `prior_education` (Art. 21 sums
ECTS *збирно* but tests GPA *посебно*).

## The one thing blocking Java

**The groupId / base package is still undecided.** You said you'd pick a new one.
Nothing Java can start without it — no `pom.xml`, so no entities, no JUnit,
no Testcontainers.

It does **not** block more SQL. Two tracks can run independently:

- **Track A (needs the groupId):** `pom.xml` → entities → port the SQL constraint tests
  to JUnit 5 + Testcontainers.
- **Track B (unblocked):** keep writing migrations.

## Next steps, in order

1. **Pick the groupId/base package.** One decision, unblocks everything Java.
   Reference repos disagree (`mk.ukim.finki.wp` vs bare `vp`), so neither binds us.

2. **`V2` — audit trail + transition guard.** The most urgent gap. Right now
   `application.status` can be `UPDATE`d to anything legal-looking with **no audit row
   and no guard** — that violates CLAUDE.md invariants 3 and 6 the moment status starts
   moving. Wants:
   - `application_status_change` (actor, timestamp, structured reason) as a real table;
   - an allowed-transition table + trigger, i.e. the **unbypassable funnel** argued for
     in `guard-bypass-in-magisterski.md`. This is the schema's most interesting piece
     for a databases course — it's the whole thesis of that note, in DDL.

3. **`V3` — mentors + Art. 20(3) capacity.** `Mentor`, accredited mentor list per
   конкурс, initial/final consent (Art. 31), and the constraint that accepted candidates
   never exceed mentor free slots. `application` currently has **no mentor FK** — it was
   deferred and needs to land here.

4. **`V4` — eligibility evaluation.** U1–U5 outcomes with `ELIGIBLE_WITH_EXCEPTION`, and
   structured rejection reason codes as an FK to a reason table (invariant 5 — free text
   alone is forbidden; magisterski's free-text `note` is the anti-pattern).

5. **Then:** documents (Art. 25), preliminary/final lists (Art. 26/27/29), appeals
   (Art. 28), enrollment + `StudyContract` (Art. 32).

6. **Ask the professor** the four questions in `open-regulatory-questions.md`. The appeal
   one blocks step 5 — Art. 28(1) grants appeal against *"листата"* (singular) from
   Art. 27(2), which defines **two** lists. Art. 28(3) makes the decision конечна, so
   guessing wrong is expensive.

## Housekeeping

- **No git remote. The repo is local only.** If it should survive the laptop, push it.
- `CLEANUP.txt` (gitignored, project root) lists everything installed on the machine and
  how to remove it — ~950 MB, mostly poppler and the postgres:17 image.
- Docker Desktop is running and auto-started your `vezilka-*` containers; `CLEANUP.txt`
  says how to put that back.
