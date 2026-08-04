# Onboarding — doctoral admissions (for the team, and for Claude Code)

Read this first if you're joining the project — whether you're a teammate or a Claude
Code session picking up the work. It orients you to where we are, how we work, and where
everything lives.

## If you're using Claude Code

`CLAUDE.md` (repo root) is loaded automatically at the start of every session — it holds
the conventions, decisions, glossary, and stack. You already have that context; you don't
need to paste it. This file is the human-readable tour on top of it.

Two project facts that were kept in the original machine's Claude Code *memory* (which is
per-user and does **not** travel through git) — worth saving to your own memory:

- **The deliverable is a working frontend+backend app, not only the database schema.** The
  schema is the primary/graded artifact, but a running app is required. Architecture:
  server-rendered Spring Boot + Thymeleaf, one app (not SPA + REST). Decided because the
  team is five generalists.
- **Five collaborators, all generalists.** Work on feature branches + PRs into `main`,
  reviewed by a teammate. Don't commit straight to `main`.

## What this project is

A system for third-cycle (doctoral / PhD) admissions at FINKI, UKIM — from opening a
конкурс through preliminary lists, appeals, the final list, and enrollment. It mirrors the
existing FINKI systems for other study cycles. Source of truth is `docs/` (the Правилник
and the professor's specification); when code and those disagree, the documents win.

## Current state (2026-08-04)

**This file is the single source of truth for project state.** Other notes link here
rather than restating it — if you update the state, update it here only.

**Database — complete for admissions.** Flyway V1–V9, each migration citing the regulation
article it enforces, each constraint tested against a real PostgreSQL 17:

| V1 | core: Call, StudyProgram, CallStudyProgram, Candidate, Application, PriorEducation |
|----|---|
| V2 | application status machine: audit trail + unbypassable DB transition guard |
| V3 | mentors, accredited-mentor slots, Art. 20(3) capacity |
| V4 | eligibility evaluation (U1–U5, three outcomes) |
| V5 | application documents |
| V6 | enrollment + study contract |
| V7 | admission lists (anonymised, immutable) |
| V8 | appeals |
| V9 | app_user — the people who log in |

**Java — the foundation and one full slice.**
- `eligibility/` — pure U1–U5 rules, no Spring or database, unit-tested in isolation.
- `workflow/` — the status-machine vocabulary and the transition exception.
- `model/` + `repository/` — entities for the core tables, validated against the schema.
- `service/` — `EligibilityService` (runs the rules, records the result),
  `ApplicationTransitionService` (the only legal way to change status),
  `CandidateApplicationService` (Slice 1), `CurrentUser`.
- `config/` — Spring Security form login with five roles, i18n, dev demo data.
- `web/` + `templates/` — home, study programmes, login, and the candidate portal.

**Roughly half the app.** The database, the hard domain logic and security are done; what
remains is mostly screens, which is the parallelisable part — see
[`work-split.md`](work-split.md).

**What's next:** slices 2–5 in `work-split.md`. Within Slice 1, document upload and appeal
filing are still open.

## How we work (the conventions worth internalising)

- **Server-rendered Spring Boot + Thymeleaf**, one app. Layered packages (`model`,
  `repository`, `service` + `service/impl`, `web`, `config`) like the `magisterski`
  reference.
- **Feature branches + PRs into `main`**, reviewed by a teammate. Small, reviewable changes.
- **The database enforces the invariants**, not just the app — every rule that *can* be a
  DB constraint *is* one (see `guard-bypass-in-magisterski.md` for why). The domain layer
  enforces them too.
- **Every migration cites its article.** Every constraint gets a test proving the database
  *rejects* the violation — the constraint is the deliverable, so an untested one is
  unverified.
- **Eligibility rule logic stays pure Java** (no Spring, no DB), so it runs fast and in
  isolation. The DB records and constrains the *result*; it does not recompute the rules.
- **User-facing strings are Macedonian via i18n keys**, never hardcoded. Domain terms come
  from the glossary in CLAUDE.md — don't invent translations or transliterate.
- **Configuration over code:** thresholds, slots, deadlines, required docs are configured
  per Call / per StudyProgram. No legal number (GPA 8.00/7.50, ECTS 300/360) is hardcoded.

## How to build and run

See the **Commands** section of `CLAUDE.md`. In short: Java 17 (set `JAVA_HOME`), then
`./mvnw test`. The schema test needs Docker running (Testcontainers). The pure eligibility
tests don't: `./mvnw -Dtest=EligibilityEvaluatorTest test`.

## The docs map

- `../regulations.pdf`, `../professor-spec.pdf` — **source of truth** (Macedonian).
- `open-regulatory-questions.md` — four ambiguities for the professor. The appeal one
  (which of Art. 27(2)'s two lists is appealable) blocks nothing built so far but should be
  answered before that area is finalised.
- `transition-map.md` — the status machine, its edges, and decisions D1–D6 (reversible
  defaults, several pending the professor).
- `guard-bypass-in-magisterski.md` — why guards live in the database, traced through the
  reference repo.
- `work-split.md` — who builds what, in detail. The build order lives there.

## Reference repos

`reference/common-model` and `reference/magisterski` are FINKI's existing systems, on disk
but **gitignored** (not in this repo). They inform conventions only — we own our schema and
database and do not follow their shared-DB pattern. CLAUDE.md records what was verified in
them; you don't need them checked out to work here.
