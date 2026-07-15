# CLAUDE.md — Doctoral Studies Management System (FINKI / UKIM)

## What this project is

A system for managing third-cycle (doctoral / PhD) studies at FINKI, UKIM.
It mirrors the existing university systems for other cycles. The first module in
scope is **admissions** (Запишување студенти на докторски студии): from opening a
call for applications through preliminary lists, appeals, final list, and enrollment.

Reference implementations (read-only, for conventions — do not copy blindly):
- `reference/common-model` — shared domain model used across FINKI systems
- `reference/magisterski` — the master's (second-cycle) system

**The PhD system is not a fork of `magisterski`.** Doctoral admissions have
different rules (mentor capacity, Стручен совет за докторски студии, anonymized
lists). Reuse the *conventions and the shared model*; re-derive the *domain*.

## Working language

- Code, identifiers, comments, commit messages: **English**.
- Domain terms come from Macedonian source documents. Use the glossary below —
  do not invent new translations, and do not transliterate.
- User-facing strings: Macedonian, but always via i18n keys, never hardcoded.

## Glossary (MK → code term)

| Macedonian | Code term |
|---|---|
| конкурс | `Call` (admission call) |
| кандидатура / пријава | `Application` |
| кандидат | `Candidate` |
| студиска програма | `StudyProgram` |
| ментор | `Mentor` |
| Совет на студиска програма | `StudyProgramCouncil` |
| Стручен совет за докторски студии | `DoctoralStudiesBoard` |
| координатор | `Coordinator` |
| прелиминарна листа | `PreliminaryList` |
| конечна листа | `FinalList` |
| приговор | `Appeal` |
| шифра / код | `applicationCode` (anonymization code) |
| договор за студирање | `StudyContract` |
| услов | `EligibilityCondition` (U1–U5) |
| слободни места | `availableSlots` |
| просек | `gpa` |
| рок | `deadline` |

## Domain rules that must never be violated

These come from the regulations, not from preference. Treat them as invariants
and enforce them in the domain layer, not just the UI.

1. **Anonymization.** Published preliminary and final lists must show
   `applicationCode`, never the candidate's name. The code↔identity mapping is
   visible only to the candidate and the study program council.
2. **Mentor capacity.** No candidate may be accepted beyond the free-slot capacity
   of accredited mentors. Admission count must reconcile with mentor slots and the
   call's `availableSlots`.
3. **Final list immutability.** Once published, the final list is immutable except
   through an explicit, audited administrative procedure.
4. **Deadlines are hard.** Submission, appeal, and enrollment actions are rejected
   outside their configured windows. Deadlines live on the `Call`, never in code.
5. **Every rejection is structured.** An `INELIGIBLE` outcome must carry a machine-
   readable reason code (insufficient ECTS, insufficient GPA, no valid English
   proof, prior studies not appropriate, incomplete documents, no mentor capacity,
   additional conditions unmet), not free text alone.
6. **Full audit trail.** Every status change records actor, timestamp, and reason.
   Decisions on appeals and eligibility are legal acts.
7. **Configuration over code.** Conditions, criteria, required documents, slot
   counts, and deadlines are configured per `Call` / per `StudyProgram`. Never
   hardcode a threshold — including GPA 8.00 / 7.50 and ECTS 300/360.

## Eligibility conditions

- **U1** — appropriate prior education (300 ECTS across cycles I+II; old-system
  postgraduate with 60 credits recognized; regulated professions ≥300 ECTS;
  integrated studies 360 ECTS).
- **U2** — GPA ≥ 8.00; exceptionally ≥ 7.50 if the program/council defines an
  exception rule.
- **U3** — English at B2 or equivalent; multiple proof types (Faculty of Philology
  certificate, international certificate, prior degree taught in English).
- **U4** — appropriateness of prior studies: a **human decision** by the study
  program council, with a workflow state. Not auto-computable.
- **U5** — additional per-program conditions, configurable.

Model these as evaluable rules with three outcomes: `ELIGIBLE`,
`ELIGIBLE_WITH_EXCEPTION`, `INELIGIBLE`.

## Application status machine

`DRAFT → SUBMITTED → UNDER_ADMINISTRATIVE_REVIEW → UNDER_ACADEMIC_REVIEW →`
`ELIGIBLE | INELIGIBLE → RANKED → PRELIMINARY_ACCEPTED | PRELIMINARY_REJECTED →`
`APPEAL_SUBMITTED → FINAL_ACCEPTED | FINAL_REJECTED → ENROLLED`

`WITHDRAWN` is reachable from most states. Transitions are explicit and guarded —
no ad-hoc status assignment anywhere in the codebase.

`Call` has its own lifecycle: `DRAFT → PUBLISHED → ACTIVE → CLOSED → ARCHIVED`,
with versioning.

## Actors

`Candidate`, `Coordinator` (study program), `Mentor`, `StudyProgramCouncil`,
`DoctoralStudiesBoard`, `SystemAdministrator`, `WebsiteAdministrator`,
administrative office. Authorization is role-based and enforced per transition.

## Source documents

- `docs/` — Macedonian regulations (~26 pages) and the professor's specification
  with use-case diagrams. **These are the source of truth.** When code and these
  documents disagree, the documents win.
- When implementing a rule, cite the article/section it comes from in a comment.

## Stack and conventions

<!-- TO BE FILLED IN by Claude after reading reference/common-model and
     reference/magisterski. Record here: language/framework version, build tool,
     package/module layout, persistence and migration approach, testing setup,
     naming conventions, how the common model is consumed (dependency vs. copy),
     and the actual build/test/run commands. Do not guess — read the repos. -->

## Commands

<!-- TO BE FILLED IN. Build / test / run / lint / migrate. -->

## How to work in this repo

- Read `docs/` before proposing domain changes. Ask when the regulation is
  ambiguous rather than inventing a rule — most ambiguities are real and need the
  professor's answer.
- Follow `reference/` conventions for structure and naming. If deviating, say why.
- Prefer small, reviewable changes. One module or one workflow phase at a time.
- Write tests for every eligibility rule and every state transition, including the
  rejection paths — those are what get audited.
- Never weaken an invariant above to make a test pass.
- Do not modify anything under `reference/` or `docs/`.
