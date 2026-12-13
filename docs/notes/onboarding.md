# Onboarding — where everything lives

An index: which file to open, where code goes, how to name things. The rules are in
`conventions.md`, commands in `STEP-BY-STEP.md`, state in `TASKS.md`.

---

## 1. The files

**The four you will actually open**

| File | What it is | Open it when |
|---|---|---|
| [`../TASKS.md`](../TASKS.md) | **The single source of state.** What each slice built, the open tasks, and the coverage audit against the spec | You want to know what to build, or you just finished something |
| [`../STEP-BY-STEP.md`](../STEP-BY-STEP.md) | The commands: clone → running app → merged PR. Plus the build pattern with real code, and troubleshooting | You are setting up, building a screen, or something broke |
| [`conventions.md`](conventions.md) | The glossary, the invariants, the four rules broken most often, and the ambiguities left open on purpose | Before your first change, and whenever a Macedonian term needs a code name |
| [`../../README.md`](../../README.md) | The front door | Never, really — it points here |

**Sources of truth** — when code and these disagree, **the documents win.**

| File | What it is |
|---|---|
| [`../sources/regulations.pdf`](../sources/regulations.pdf) | The Правилник (Универзитетски гласник бр. 530, 31.12.2020). ~26 pages, Macedonian |
| [`../sources/professor-spec.pdf`](../sources/professor-spec.pdf) | The professor's specification, with use-case diagrams |
| [`../sources/kni_doktorski_elaborat.pdf`](../sources/kni_doktorski_elaborat.pdf) | The КНИ accreditation elaborate — source of the V22/V23 course catalogue |

They are scanned text — `brew install poppler` (or `apt install poppler-utils`) and use
`pdftotext` to search them.

**These notes** (`docs/notes/`)

| File | What it is |
|---|---|
| `onboarding.md` | This file — the index |
| [`open-regulatory-questions.md`](open-regulatory-questions.md) | Seven ambiguities in the Правилник, **still unanswered**, each with the reading currently encoded and what breaks if it is wrong |
| [`transition-map.md`](transition-map.md) | The status machine: 14 states, 18 edges, who may drive each, and decisions D1–D6 |

**`background/`** — settled reasoning, kept because it is still *true*, not because it is
still *actionable*. Read it to understand why something is the way it is. **Never read it as
a task list.**

| File | What it is |
|---|---|
| [`background/reference-conventions.md`](background/reference-conventions.md) | What the reference repos do, and which of it we deliberately do not copy |
| [`background/guard-bypass-in-magisterski.md`](background/guard-bypass-in-magisterski.md) | Why our guards live in the database, traced with line numbers through the reference repo |
| [`background/transition-map-open-questions.md`](background/transition-map-open-questions.md) | D1–D6 as originally posed, before they were decided. Useful when a reversible default finally gets reversed |

> ⚠️ **One thing to know before you read `open-regulatory-questions.md`:** question #2 (which
> of Art. 27(2)'s two lists is appealable) is **no longer hypothetical.** V8 encoded Reading A
> as a CHECK constraint, so only `PRELIMINARY_REJECTED` and `INELIGIBLE` candidates may
> appeal. Changing it now costs a migration.

---

## 2. Where code goes

**Layer first, then section**, under `src/main/java/mk/ukim/finki/phd/`. Each layer is split
into the same sections, so a feature's files are found by the same path in every layer:

| Section | What belongs there | Examples |
|---|---|---|
| `common` | What every section uses: the конкурс and its programmes, users, candidates, mentors, the application itself, and the transition funnel | `Call`, `Application`, `AppUser`, `CurrentUser`, `ApplicationTransitionService` |
| `admission` | Slices 1–4: applying, administrative and academic review, ranking, lists, appeals, the конечна листа, mentor consent | `PriorEducation`, `Appeal`, `AdmissionList`, `EligibilityService` |
| `enrollment` | Slices 5–6: the договор, the досие, the course catalogue and subject signing | `StudyContract`, `DoctoralStudent`, `Course`, `SubjectEnrolmentService` |
| `progress` | Slice 7: annual progress reports | `DoctoralAnnualReport`, `AnnualReportService` |
| `activities` | Slice 8 (Art. 42): the seminars and annual conferences: events, the students' submissions, and their notifications | `ActivityEvent`, `ActivitySubmissionService`, `ActivityNotifications` |

| Folder | Holds |
|---|---|
| `model/<section>/` | JPA entities — one per table, mirroring it exactly |
| `model/enumerations/` | Every enum, whatever section uses it: `ApplicationStatus`, `ActorRole`, `SignatoryRole`, the eligibility vocabulary (`ConditionOutcome`, `RejectionReason`, …) |
| `model/exceptions/` | Every domain exception, incl. `TransitionNotAllowedException` |
| `repository/<section>/` | Spring Data interfaces — in the section of the entity they serve |
| `service/<section>/` | Service **interfaces** (and `CurrentUser`, in `common`) |
| `service/<section>/impl/` | The implementations. `@Transactional` lives here |
| `web/<section>/<area>/` | `@Controller`s, one folder per functional area — `web/admission/council/`, `web/enrollment/mentor/`, `web/common/call/`. `progress` has one area, so its controllers sit in `web/progress/` directly |
| `web/common/` | The cross-cutting web pieces: `GlobalExceptionHandler`, `GlobalModelAttributes`, home, login, registration |
| `web/dto/` | DTOs that cross the web boundary. **There is no `model/dtos`** — deliberately |
| `config/` | Security, i18n, dev seed data |
| `eligibility/` | The U1–U5 rules. **Pure Java — no Spring, no database.** Keep it that way |
| `subjects/` | The elaborate's subject-selection rules. Pure Java, same as `eligibility/` |

Tests mirror the main package, so `AppealFilingTest` sits in `service/admission/`.

And under `src/main/resources/`:

| Folder | Holds |
|---|---|
| `templates/<area>/` | Thymeleaf views, named by **area** only (`templates/council/`) — no section level, because the area names are already unique |
| `db/migration/` | Flyway migrations |
| `messages*.properties` | i18n bundles — three of them |
| `static/css/` | `app.css` |

### Own your folder

`<area>` is the screen group you're on — `review`, `council`, `appeals`, `board`, `enrollment`.
Controllers go in `web/<section>/<area>/`, templates in `templates/<area>/`.

**Which section?** The one whose slice the class serves. Something two sections need goes in
`common` — but only once a second section actually needs it; don't pre-share. An entity
referenced from another section is fine (`DoctoralStudent` points at an `Application`); a
section importing another section's *service* is a sign the code is in the wrong place.

**Four files everyone collides on.** Keep edits small, and say so in the group chat:

```
src/main/resources/templates/fragments.html
src/main/resources/static/css/app.css
src/main/resources/messages*.properties
src/main/java/mk/ukim/finki/phd/config/SecurityConfig.java
```

---

## 3. Naming

| Thing | Rule | Example |
|---|---|---|
| **Migration** | `V<n>__snake_case.sql`, plain sequential integer. **Claim the number in the group chat first.** Cite the Правилник article in a header comment. **Never edit an applied one** — Flyway checksums them | `V29__prior_education_guard.sql` |
| **Branch** | `feature/<task-id>-short-name`, using the ID from `TASKS.md`, off `develop` (PR back into it, never into `main`) | `feature/TX.4-status-timeline` |
| **PR title** | Starts with the task ID | `TX.4 — status history timeline` |
| **Entity** | Singular, matching the table in `@Table(name = ...)` | `AdmissionListEntry` → `admission_list_entry` |
| **Service** | Interface `XService` in `service/<section>/`, impl `XServiceImpl` in `service/<section>/impl/` | `AppealService` / `AppealServiceImpl` |
| **Controller** | `<Area>Controller` in `web/<section>/<area>/` | `web/admission/council/CouncilController` |
| **Template** | `templates/<area>/<screen>.html`, lowercase, hyphenated | `templates/council/eligibility.html` |
| **i18n key** | Dotted, prefixed by area. Add to **all three** bundles — `messages`, `messages_en`, `messages_mk` | `review.queue.heading` |
| **Test** | `<ClassUnderTest>Test`, mirroring the main package | `AppealServiceTest` |

**Code, identifiers, comments and commit messages are English.** User-facing strings are
Macedonian, but always through an i18n key — never hardcoded. Domain terms come from the
glossary in [`conventions.md`](conventions.md): don't invent translations and don't transliterate.

---

## 4. The migrations, at a glance

The tests run the Flyway migrations against PostgreSQL 17. V26 arrived from upstream without
a citation. Its constraints are covered by `V26_named_constraints_tests.sql`.

| | |
|---|---|
| **V1** | core: Call, StudyProgram, CallStudyProgram, Candidate, Application, PriorEducation |
| **V2** | application status machine: audit trail + the unbypassable DB transition guard |
| **V3** | mentors, accredited-mentor slots, Art. 20(3) capacity |
| **V4** | eligibility evaluation (U1–U5, three outcomes) |
| **V5** | application documents |
| **V6** | enrollment + study contract |
| **V7** | admission lists (anonymised, immutable) |
| **V8** | appeals |
| **V9** | `app_user` — the people who log in |
| **V10** | administration tools: the unrestricted `SYSTEM_ADMIN` role |
| **V11** | `MENTOR` as an actor with a login, for Art. 31 consent |
| **V12** | coordinator may also perform the academic review (the ambiguity is left open) |
| **V14** | display order for document types |
| **V15** | the Art. 20(5) конкурс fields; mentor list required before publication |
| **V16** | рок за приговор, enforced |
| **V17** | рок за запишување, enforced |
| **V18** | a договор signature may be withdrawn until enrollment |
| **V19** | конечна листа refused while candidatures are unresolved |
| **V20** | a конкурс may be deleted only while DRAFT |
| **V21** | прелиминарна листа refused while candidatures are under review |
| **V22** | `professor`, `course`, `course_teacher` — person ≠ accredited ментор (elaborate) |
| **V23** | the КНИ course catalogue, seeded from the elaborate's tables |
| **V24** | subject enrolment and the mentor's signature |
| **V25** | the elaborate's four subject-selection rules |
| **V26** | annual progress reports and conference participation for enrolled students |
| **V27** | column-scoped triggers re-check only when their columns actually change |
| **V28** | `application_code` wide enough for every programme code (Art. 26(3)) |
| **V29** | prior education frozen once the application leaves DRAFT (Art. 21, 23(1)) |
| **V30** | subject selection locks, so concurrent adds cannot break V25's upper bounds |
| **V31** | V26's conference guard lets `ON DELETE CASCADE` through |
| **V32** | `version` columns on `application` and the annual report: JPA refuses a write from a stale copy instead of silently losing the other edit |
| **V39** | the совет's acts are the совет's again: V12's `COORDINATOR` copies of T5–T9, T13, T14 deleted (RC.1, Art. 11, 23(1), 27(2), 28) |
| **V40** | a прелиминарна листа only once the конкурс is CLOSED, when nobody can still apply (RC.6, Art. 26(1)) |
| **V41** | subject selection per the Правилник: generic courses not counted per teacher (Art. 38(3)), the Art. 34(1) structure on signing, at most 30 ECTS a semester (Art. 74(1)); the numbers on `study_program` (RC.4, RC.5) |
| **V42** | the `DEAN` actor; a DEAN signature on the договор must come from a DEAN account (RC.2, Art. 32(2)) |
| **V43** | a mentor's consent is frozen once it has had legal effect: INITIAL from admission, FINAL from enrollment (RC.10, Art. 31) |
| **V44** | after enrollment a subject's signature cannot be withdrawn: changes need a молба and the совет (RC.13, Art. 37(3)-(4)) |
| **V63** | the молба itself (RC.13b): the student or mentor files it, the совет decides, and an approved one releases each subject it drops, once |
| **V72** | the совет's review of a selection with subjects from another programme (T6.8, elaborate p.18): the outcome, the electives it covered, and a view of the cases still open |
| **V74** | who decides on the student's yearly report is rows: the student submits, the mentor approves, the совет decides (RC.7, Art. 41(3) by analogy; to be confirmed, open question #14) |
| **V75** | an ended student status frees the mentor's place (Art. 86(2)), and a мирување may record until when it was granted (Art. 78(3)) (RC.15) |
| **V55, V56** | `notification_outbox`, the e-mails waiting to be sent, and `in_app_notice` (A42.8) |
| **V58** | `activity_definition`: the five Art. 42 obligations of each programme, as rows |
| **V59** | `activity_event`: a seminar round or annual conference, and its lifecycle |
| **V60, V61** | `activity_submission`, its lifecycle, and what it must contain when submitted (Art. 42(2), 42(4)) |
| **V62** | a submission's documents, versioned and never changed |
| **V66** | one live submission per student and obligation, also when two are submitted at once |
| **V70** | a conference is published at least 7 days before it is held, also when its date moves (Art. 42(4)) |
| **V71** | a doctoral student's current semester and its history |
| **V76** | every student has a semester: calculated once, from the start of teaching, for those enrolled before V71 (A42.0d) |
| **V77** | commission membership, composition and approval for each submission (A42.3) |
| **V78** | conference outcomes, signatures and the requirements for holding and archiving an event (A42.5) |
| **V45** | the матичен број is assigned on enrollment, never typed by the student (RC.11, Art. 89(1)) |
| **V46** | the рок for deciding приговори, between filing and the конечна листа; overdue appeals are flagged, not refused (RC.9, Art. 30) |
| **V47** | the mentor list: no additions after the рок за пријавување, no withdrawal under a pending candidate, confirmed by the Стручен совет before publication (RC.12, Art. 8, 46) |
| **V48** | the 7.50 exception carries the совет's own conditions, and is granted only when the совет finds them met (RC.8, Art. 21) |
| **V49** | the administrator leaves a final decision only with a written reason in the audit trail (RC.21, Art. 28(3), 29(3)) |
| **V50** | the конкурс in English: an `_en` twin of every Art. 20(5) text, required for publication (RC.19, Art. 20(1)) |

**There is no V13.** The number was skipped while numbering and never existed in any branch.
Nothing is missing; don't go looking for it. **V33–V38 are claimed on `cross-cutting-tasks`**
and arrive when it merges, which should happen before V39–V42 reach a shared database
(Flyway refuses a lower number after a higher one). **The next free number is one past the
highest claimed, here or on an open branch; claim it in the group chat.**
