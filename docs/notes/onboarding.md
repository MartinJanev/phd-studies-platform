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
- **Five collaborators, all generalists.** Work on feature branches + PRs into `main`.
  Don't commit straight to `main`. **Review goes to @avonamolos** — `.github/CODEOWNERS` is
  `* @avonamolos`, so she is requested automatically and is the only approver.

## What this project is

A system for third-cycle (doctoral / PhD) admissions at FINKI, UKIM — from opening a
конкурс through preliminary lists, appeals, the final list, and enrollment. It mirrors the
existing FINKI systems for other study cycles. Source of truth is `docs/` (the Правилник
and the professor's specification); when code and those disagree, the documents win.

## Current state (2026-08-05)

**This file gives the shape of the project in prose.** For *what is built and what is
missing, feature by feature against the professor's specification*, the authority is
[`spec-coverage.md`](spec-coverage.md) — it is checked line by line against the spec and is
the file to update when you finish something. Keep this one for orientation; keep the
detail there.

**Database — complete for admissions.** Flyway V1–V14, each migration citing the regulation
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
| V10 | administration tools: the unrestricted `SYSTEM_ADMIN` role |
| V11 | `MENTOR` as an actor with a login, for Art. 31 consent |
| V12 | coordinator may also perform the academic review (the ambiguity is left open) |
| V14 | display order for document types |

There is **no V13** — the number was skipped while numbering and never existed. Nothing is
missing. The next free number is **V15**.

**Java — the foundation, the candidate portal, and the actors around it.**
- `eligibility/` — pure U1–U5 rules, no Spring or database, unit-tested in isolation.
- `workflow/` — the status-machine vocabulary and the transition exception.
- `model/` + `repository/` — entities for the core tables, validated against the schema.
- `service/` — `EligibilityService` (runs the rules, records the result),
  `ApplicationTransitionService` (the only legal way to change status),
  `CandidateApplicationService` (Slice 1), `DocumentStorage`, `RegistrationService`,
  `CurrentUser`.
- `config/` — Spring Security form login, seven roles, i18n, dev demo data.
- `web/` + `templates/` — home, study programmes, login, self-registration, the candidate
  portal (including document upload and the proposed-mentor picker), конкурс management for
  the coordinator, the mentor's consent screens, and the administration tools.

**Roughly half the app.** The database, the hard domain logic and security are done; what
remains is mostly screens, which is the parallelisable part — see
[`work-split.md`](work-split.md).

**What's next:** [`spec-coverage.md`](spec-coverage.md) ends with a ranked shortest path to
a complete demo — coordinator configuration screens first, then slices 2–5. Slice 1 is
finished apart from appeal filing, which is coordinated with Slice 4.

## How we work (the conventions worth internalising)

- **Server-rendered Spring Boot + Thymeleaf**, one app. Layered packages (`model`,
  `repository`, `service` + `service/impl`, `web`, `config`) like the `magisterski`
  reference.
- **Feature branches + PRs into `main`**, reviewed by @avonamolos (the sole code owner).
  Small, reviewable changes — under ~30 changed files.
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

**[`../../STEP-BY-STEP.md`](../../STEP-BY-STEP.md) is the full walkthrough** — prerequisites,
database, demo accounts, and what to click. In short: Java 17 (set `JAVA_HOME`), then
`./mvnw test`. The schema test needs Docker running (Testcontainers). The pure eligibility
tests don't: `./mvnw -Dtest=EligibilityEvaluatorTest test`.

## The docs map

- `../regulations.pdf`, `../professor-spec.pdf` — **source of truth** (Macedonian).
- `../../STEP-BY-STEP.md` — the commands: clone → running app → your first merged slice.
  Send new teammates there first.
- `spec-coverage.md` — **what is built and what is missing**, checked line by line against
  the professor's specification. The file to update when you finish something.
- `open-regulatory-questions.md` — four ambiguities for the professor, still unanswered.
  ⚠️ The appeal one (which of Art. 27(2)'s two lists is appealable) **is no longer
  hypothetical**: V8 encoded Reading A as a CHECK constraint, so only `PRELIMINARY_REJECTED`
  and `INELIGIBLE` candidates may appeal. Changing it now costs a migration.
- `transition-map.md` — the status machine, its edges, and decisions D1–D6 (reversible
  defaults, several pending the professor).
- `guard-bypass-in-magisterski.md` — why guards live in the database, traced through the
  reference repo.
- `work-split.md` — who builds what. **§10 at the end is the full inventory:** every slice
  explained, every entity still to write, every screen, how big each is, and a flow showing
  how they hand work to each other.

## Reference repos

`reference/common-model` and `reference/magisterski` are FINKI's existing systems, on disk
but **gitignored** (not in this repo). They inform conventions only — we own our schema and
database and do not follow their shared-DB pattern. CLAUDE.md records what was verified in
them; you don't need them checked out to work here.
