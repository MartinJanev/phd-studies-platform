# Multi-module setup — design

**Date:** 2026-10-15 · **Branch:** `docs/multi-module-setup` (stacked on `docs/cleanup-stale-state`)

## Intent

The admissions module (Slices 0–6) is built. The project now moves on to *other modules* of the
doctoral-studies system, but **which module comes next is not decided**. This phase prepares the
repository so that whoever starts module 2 can do so without first untangling the assumption that
admissions is the whole system.

**Explicitly out of scope — nothing speculative is built.** No student lifecycle, no deadline
tracking, no mentor-of-record, no multi-role accounts, no new screens or migrations. Those depend
on what module 2 turns out to need. Instead, the seams that block them are *documented*, with their
options worked out, so module 2 decides them deliberately.

**Success:** a team member picking module 2 opens one note, knows where their code goes, what they
may reuse, and which four decisions they must make before writing schema.

## Decisions taken while brainstorming

| Question | Decision | Why |
|---|---|---|
| What defines the next module? | Not decided | No new professor spec yet |
| How deep should setup go? | Conventions + docs; no foundations built | "We don't have info on what exactly is needed" |
| Multi-role accounts? | **Defer and document** | Real schema change (V9 CHECKs, `CurrentUser`, `SecurityConfig`) whose right shape depends on the module |
| Move admissions into `model/admissions/` etc.? | **No** | Churns every import while TX.* tasks are in flight on a five-person team |

## Section 1 — where a new module's code goes

Layer first, then module. Consistent with the existing CLAUDE.md Decision to follow magisterski's
layered structure, which itself sub-packages `model/{magister,shared,accreditations,…}`.

```
model/                       admissions + shared kernel — unchanged, no files move
model/<module>/              each new module's entities, e.g. model/thesis/
repository/<module>/
service/<module>/  (+ impl/)
web/<module>/
templates/<module>/
db/migration/                one global sequence (V26, V27, …) — never per-module numbering
```

- **Admissions stays where it is.** The asymmetry (flat packages = admissions + shared kernel) is
  documented, not refactored.
- **Shared kernel**, which a module may reference: `AppUser`, `StudyProgram`, `Professor`, `Mentor`,
  `Course`, `DoctoralStudent`, `ActorRole`, `CurrentUser`, and the `ApplicationTransitionService`
  pattern. A module that needs to *change* one of these does so in its own PR first.
- **Anchor:** post-admission modules hang off `doctoral_student`, never off `application`. Slice 6 is
  the one exception, because its gate (`FINAL_ACCEPTED`) precedes the `doctoral_student` row.
- **Unchanged for every module:** guards in the database; one audit table per status machine with
  actor, timestamp and structured reason; i18n keys prefixed by area, in all three bundles; every
  migration cites its article.

## Section 2 — the docs

### New: `docs/notes/adding-a-module.md`

1. **Where the code goes** — Section 1 above, plus the shared-kernel list.
2. **Candidate modules** — the Правилник chapters after admission, with articles and what exists:

   | Ch. | Topic | Articles | Exists today |
   |---|---|---|---|
   | IV | Структура на студиските програми — курсеви, ЕКТС, ментор/коментор, промена на ментор | 33–48 | Partly: Slice 6 subject selection + signing |
   | V | Пријава, оцена и одбрана на докторски труд | 49–71 | Nothing |
   | VI | Издавање на јавни исправи — уверение, диплома, почести | 72–73 | Nothing |
   | VII | Други правила — кредити по семестар, рок за завршување, мирување, прекин, премин, престанок | 74–88 | Nothing |
   | VIII | Евиденции — матична книга, досиеја, главна книга на докторирани | 89 | Only `doctoral_student` |

   Chapters IX–X (Art. 90–95) are application and transitional provisions, not modules. Ranges were
   checked with plain `pdftotext docs/sources/regulations.pdf` (no `-layout`): `-layout` keeps the two
   columns readable but interleaves them, so it scrambles article order across a page.
3. **Decide these first** — the four seams, each with its options:
   - **Identity.** `app_user.role` is a single column; V9 ties `CANDIDATE` ↔ `candidate_id` and
     `MENTOR` ↔ `mentor_id`. An enrolled student is still a `CANDIDATE`; one professor holding two
     duties needs two accounts. Options: (A) promote `CANDIDATE` → `STUDENT` on enrollment;
     (B) multi-role via a `user_role` table and an acting-role picker limited to held roles;
     (C) derive `STUDENT` at login from `doctoral_student`. Thesis commissions may fit a per-case
     assignment better than any role.
   - **The student anchor.** `doctoral_student` is keyed on `application_id`, and
     `doctoral_student_status_ck` allows only `'ENROLLED_DOCTORAL'`. The Правилник lifecycle —
     6-year рок (Art. 76(1)), extension ≤ 2 years (76(3)), мирување pausing the рок (77), прекин (79),
     престанок freeing the mentor's place (76(2), 78(4), 86) — is recorded for whichever module needs
     it. Read together with **TX.8** and open question #5.
   - **Mentor of record.** The mentor exists only as `application.proposed_mentor_id`; no коментор
     (Art. 47(2)) and no change of mentor (Art. 48).
   - **Mentor capacity across years.** Slots are per конкурс (V3, `call_study_program_mentor`);
     Art. 46(2) and 86(2) describe places freeing between конкурси.
4. **Starting checklist** — read the governing chapter of the Правилник; add the module's glossary
   sub-table to CLAUDE.md; add a module section to `TASKS.md`; add any new `actor_role` rows by
   migration; cite the article in every migration header.

### Edits to existing files

| File | Change |
|---|---|
| `CLAUDE.md` | "What this project is": a system of modules; admissions = module 1, built; next module undecided → pointer to the new note. One-line package rule under the layered-structure Decision. Glossary note: the table is admissions; new modules add a sub-table. **Stays under 40,000 characters** (37,508 before; `wc -c` counts bytes, and Cyrillic is 2 bytes a character). |
| `docs/TASKS.md` | Existing content under a **Module 1 — Admissions** heading; a short **Next module — not chosen** section pointing to the new note. |
| `README.md` | Title and intro say doctoral-studies system; layout block shows `<layer>/<module>/`; link to the new note. |
| `pom.xml` | `<description>` → doctoral studies management system. `artifactId`/`name` unchanged. |
| `docs/notes/onboarding.md` | "Own your folder" no longer says `model/` stays flat; the new note is in the index. |

### Deliberately unchanged

- **`phd-admissions` artifact and GitHub repo name** — renaming the repo is outward-facing for the
  whole team; a separate decision.
- **The nav bar** — one module; grouped when module 2 lands.
- **`app.title`** — already "Докторски студии — ФИНКИ".

## Verification

- Every relative Markdown link in the touched files resolves.
- `python3 -c "print(len(open('CLAUDE.md',encoding='utf-8').read()))"` < 40,000 (characters, not bytes).
- `./mvnw -q test-compile` passes after the `pom.xml` edit.
- No file under `src/main/java`, `src/main/resources/db`, `reference/` or `docs/sources/` changes.
