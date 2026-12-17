# TASKS — what is built, and what is left

**This is the single source of project state.** What is done, what is not, and what to do
next all live here. No other file tracks status: `notes/conventions.md` holds the rules and
the glossary, `STEP-BY-STEP.md` the commands and the build pattern, and this file holds what
is left to do.

**Last verified against the code: 2026-11-25** (the H.2 audit). Verified means each ☐ below was checked
by reading `src/`, not copied forward from an older note.

---

## How to use this file

1. **Pick a task** from [Open tasks](#open-tasks).
2. **Claim it in the group chat** so two people don't silently start the same one.
3. **Branch as `feature/TX.4-status-timeline`** off `develop`, and
   title the PR into that branch `TX.4 — …`, so the review and the task line up without
   anyone explaining which is which.
4. **Tick the box in the same PR** that does the work. A task ticked in a later "docs" PR
   is a task that was ticked from memory.
5. **Read [`STEP-BY-STEP.md`](STEP-BY-STEP.md) §10 first** — it has the real code for
   entity → repository → service → controller → template, and the file to copy each from.

**Before you build anything here, check it doesn't already exist.** This file will drift
like every other; `ls src/main/java/mk/ukim/finki/phd/model/` and a grep cost you thirty
seconds and are always right. If you find a line here that is already done, tick it — that
is a real contribution, not an errand.

**Sizes:** **S** ≈ an evening · **M** ≈ a weekend · **L** ≈ the biggest single thing on the board.

**Blocked? Don't wait.** Log in as `admin` and force the status you need, or edit the row:
`docker exec -it phd-db psql -U phd -d phd`.

---

## What is built

The whole admissions flow runs end to end from the UI, from an empty конкурс to an enrolled
doctoral student with a signed subject list. One application moves through the slices left to
right; **the handoff between slices is always a status**.

```
 Slice 0        Slice 1        Slice 2          Slice 3              Slice 4             Slice 5 / 6
 конкурс   →   кандидат  →  админ. служба →  совет/координатор →  совет + стручен  →  запишување, предмети
 setup          DRAFT →        SUBMITTED →      U1–U5, RANKED,       приговори,          ENROLLED, договор,
                SUBMITTED      UNDER_ACADEMIC   прелиминарни листи   FINAL_*             потпис од ментор
```

| Slice | What it does | Login | Routes | Migrations |
|---|---|---|---|---|
| **0 — Конкурс setup** | Create a DRAFT, Art. 20(5) fields, programmes, required documents, mentor accreditation, the full lifecycle; public `/open-calls` | `koordinator` | `/calls/**`, `/open-calls` | V15, V20 |
| **1 — Candidate portal** | Register, apply, prior education per cycle, propose a mentor, upload, submit, file a приговор | `ana` | `/my/**` | V1, V5, V8, V16 |
| **2 — Administrative review** | Document completeness: on to academic review, or `INELIGIBLE` / `INCOMPLETE_DOCUMENTS` | `sluzba` | `/review/**` | V2, V5 |
| **3 — Academic review & ranking** | U1–U5 with U4/U5 as human decisions, ranking by the совет, both прелиминарни листи | `sovet` | `/council/**` | V4, V7, V21 |
| **4 — Appeals & final list** | Council rules on a приговор once; the Стручен совет confirms and publishes the конечна листа | `sovet`, `strucen` | `/appeals/**`, `/board/**` | V8, V19 |
| **5 — Enrollment & contract** | Mentor consent, договор, three signatures, `ENROLLED`, досие | `ana`, `mentor`, `koordinator` | `/mentor/**`, `/enrollment/**` | V3, V6, V17, V18 |
| **6 — Subjects & mentor signature** | Course catalogue from the КНИ elaborate; mentor picks and signs subjects from `FINAL_ACCEPTED` | `mentor` | `/mentor/candidates/{id}/subjects` | V22–V25 |
| **7 — Annual progress reports** | Enrolled students record yearly progress and conference activity; mentor reviews first, then the совет approves or requests changes (V74; to be confirmed, #14). The координатор only reads them | enrolled candidate, `mentor`, `sovet`, `koordinator` | `/my/progress/**`, `/mentor/progress/**`, `/reports/**` | V26, V74 |
| **8 — Seminars & annual conferences** (Art. 42), *in progress* | Applications, О12, public agendas, reminders, e-mails, commissions, conference outcomes, signed minutes and retakes. Seminar review and the досие remain open (A42.4, A42.6) | `koordinator`, `sovet`, `student`, `mentor`, `strucen` | `/activities/**`, `/my/activities/**`, `/conferences`, `/commissions/**` | V55, V56, V58–V62, V66, V70, V71, V76–V78 |

Conference participation is research activity, separate from course enrolment. It is
informational here: no conference count or annual deadline is enforced until the governing
programme rules are confirmed. Conference evidence is an optional DOI/URL reference; this
slice does not upload evidence files.

### Before you change a built slice

The task lists are gone; the git history has them (`git log --grep 'Slice'`). What is kept is
what still bites:

- **Ranking is not computed, and must not be.** Art. 27(1) ranks «врз основа на условите и
  критериумите … утврдени со Конкурсот», and the criteria are free text per конкурс
  (`call.selection_criteria`). The screen takes the order from the совет; a ranking must be a
  complete 1..n — a gap or a tie is refused rather than guessed.
- **Art. 26(2)'s посебна листа holds two kinds of candidate**: those who failed the условите
  (`INELIGIBLE`) and those who met them but ranked below the places (`PRELIMINARY_REJECTED`).
- **`ELIGIBLE_WITH_EXCEPTION` and `ELIGIBLE` are the same status**, deliberately — the Art. 21
  7.50 route lives on the U2 condition row, not on `application.status`.
- **`PENDING` on the eligibility screen is not a rejection.** Saving with U4 pending records the
  work and leaves the application at the gate; only a conclusive evaluation transitions it.
- **A column-scoped trigger must early-return when its columns are unchanged.** Hibernate
  names every column in every UPDATE, and PostgreSQL fires `UPDATE OF col` whenever `col` is
  named. V1's submission window and V24's course check forgot this and froze every
  application of a CLOSED конкурс, and every subject of a deactivated course (fixed in V27).
- **`DocumentStorage` follows the transaction:** `delete` happens on commit, and `store` is
  undone on rollback. Don't add compensating deletes around it.
- **A no-op transition is not an illegal one.** V2's guard returns early when the new status
  equals the old, so a service that must refuse re-entry has to check explicitly
  (`AppealService` does).
- **An uncaught exception becomes `templates/error.html`, never Whitelabel.** `GlobalExceptionHandler`
  maps `IllegalArgumentException` → 404, `IllegalStateException` / refused transition / DB
  refusal → 409, bad parameters → 400, and never shows the exception text. A controller's
  own `try/catch` still wins — catch locally when the user needs a specific message.
- **The lists refuse to form while candidatures are unresolved** — V21 for the прелиминарни,
  V19 for the конечна (`APPEAL_SUBMITTED` above all). The database is the authority; the
  service check and the screen warning only make it legible.
- **`rank` on the конечна листа is inherited from the прелиминарна, never invented.** Numbering
  by `applicationCode` would publish arrival order looking like merit.
- **`admission_list.published = true` requires `published_at` and `published_by`.** Set all
  three together or the insert fails.
- **Accepting an appeal may still fail by design** if mentor consent/capacity or programme
  places are missing; the ruling rolls back and the appeal stays open.
- **Конкурс configuration is DRAFT-only**, because amending a published конкурс is open
  question #3, not an edit. `study_duration_years` is nullable on purpose — read it through
  `CallStudyProgram.effectiveDurationYears()`.
- **Creating new document types is deliberately not allowed.** `OTHER` is the escape hatch for
  *"други документи утврдени во конкурсот"*.
- **Slice 6's source is the elaborate, not the Правилник** — cite its table, not an article.
  Selection rules are enforced twice (`SelectionRules` + V25/V41); rule 1 and the Art. 34(1)
  structure are lower bounds, so they are checked at signing, not on insert. Задолжителни
  предмети are outside the elaborate's rules, but Art. 34(1) requires both. Four
  courses have no code in the source — **do not invent them**.

**Slice 8 (Art. 42):**

- **Events and submissions have their own funnels.** Change a status only through
  `ActivityEventTransitionService` / `ActivitySubmissionTransitionService`, never with `save()`.
  The edges are rows (V59, V60), so a new step is an `INSERT`, not a trigger rewrite.
- **What a step needs travels with the step.** `ActivityEventService.step` sets the date, venue and
  representative and changes the status in one UPDATE, because the guard checks them together.
  Don't save the fields first and step afterwards.
- **The 7-day notice is checked again whenever the date moves** (V70, Art. 42(4)). It counts full
  24-hour days from `activity_definition.notice_days_min`, for conferences only. A conference dated
  less than 7 days away can be SCHEDULED but not PUBLISHED; the publish form takes a new date.
- **An agenda clash shows up at commit, not at `save()`.** The position's UNIQUE is deferred so that
  two talks can swap, so move them in one transaction.
- **One live submission per student and obligation, across all events** (V61, V66). Only WITHDRAWN
  and NOT_PASSED free the obligation.
- **`member_only` transitions require an approved commission** (V77). Each accepted talk needs
  a recorded outcome before HELD and all three signatures before ARCHIVED (V78).
- **A returned application cannot be resubmitted after the deadline** (open question #26).
- **The semester is recorded but blocks nothing** (V71, open question #13). It only decides which
  reminders the home page shows.
- **Documents are versioned and never changed or removed** (V62). Their types are in
  `activity_document_type`; `document_type` is the admission checklist.
- **`NotificationService.enqueue` needs the caller's transaction**, so a step that is rolled back
  mails nobody. Don't wrap it in one of its own.
- **О12 lists accepted applications only**, and warns on screen about those not checked yet. A
  printed form gets `print-page` on its `<main>` and `no-print` on what stays off the paper.
- **V26's `student_conference_participation` is about external conferences.** Don't extend it.

---

## Open tasks

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ✅ | **T6.8** | **The Совет's review of cross-programme subject choices.** Rule 4 of the elaborate (p.18) is a review obligation, not a bar to signing; `selection_needing_council_review` (V25) surfaces the cases and nothing acted on them *Done (V72):* `SP_COUNCIL` sees the waiting selections at `/council/cross-programme`, opens one to compare the electives, and records „нема преклопување“ or the measures it takes. The database keeps which electives were reviewed; an elective added later opens the case again. The mentor sees the outcome on the subject screen. Nothing waits for the review. Which council is meant is open question #23 | M | — | `db/migration/`, `service/enrollment/`, `web/enrollment/council/` |

### Cross-cutting

> Not owned by a slice. TX.8, TX.10 and TX.11 each waited on an open regulatory question; TX.8 and TX.10 took reading A of #5, TX.11 reading C of #7 — all three as assumptions, written up in `open-regulatory-questions.md`.

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ✅ | **TX.1** | **Take the remaining flash messages through i18n.** 8 hardcoded Macedonian `notice` strings survive in 3 controllers — `CandidateApplicationController` (4), `AdminController` (3), `MentorController` (1); `grep -n 'addFlashAttribute("notice", "' -r src/main/java` finds them. `RegistrationController` already does this correctly with `errorKey` — **copy its pattern** | M | — | `web/**`, `messages*.properties` ⚠️ shared |
| ✅ | **TX.2** | **Friendly "disallowed document format" message.** The FK rejects it, but the user sees a raw database error | S | — | `web/admission/candidate/` |
| ✅ | **TX.3** | **Stop surfacing raw `e.getMessage()` to users** — several controllers pass exception text straight to the view. Related to TX.1 and TX.2 | M | TX.1 | `web/**` |
| ✅ | **TX.4** | **Status history timeline** on the candidate's application detail. `application_status_change` already holds every step with actor and timestamp; nothing displays it | S | — | `web/admission/candidate/`, `templates/candidate/` |
| ✅ | **TX.5** | **`@WebMvcTest` coverage for the new screens.** The конкурс, review, council, appeal, mentor and enrollment screens have tests; `CandidateApplicationController`, `BoardController`, `AdminController` and `OpenCallController` have none | M | — | `src/test/java/.../web/` |
| ✅ | **TX.6** | **Let `SYSTEM_ADMIN` edit a конкурс, and let a `DRAFT` конкурс's рокови be edited.** The admin tools edit applications but not конкурси; and a конкурс's five deadlines cannot be changed after creation even while it is still `DRAFT` and nobody has applied | M | — | `web/common/call/`, `web/common/admin/`, `templates/call/` |
| ✅ | **TX.8** | **A студентско досие outlives its enrollment.** `SYSTEM_ADMIN` can move an application out of `ENROLLED` and `doctoral_student` stays — V6 guard 3 checks the status only at INSERT. Leaves a матичен број on an application that is not enrolled. **Done (V34), reading A of `open-regulatory-questions.md` #5:** the move out of `ENROLLED` is refused while a досие exists; `SYSTEM_ADMIN` undoes a mistaken enrollment explicitly at `/admin/applications`. A student who *leaves* is RC.15, not this | M | — | `db/migration/`, `service/*/impl/` |
| ✅ | **TX.9** | **Nothing scopes a `COORDINATOR` to a programme.** Any координатор could affix the Art. 32(2) `HEAD` signature to *any* договор, and the same gap applied to `/council/**`. **Closed by V36:** `app_user_study_program` links an account to its programmes, `actor_role.programme_scoped` says which roles are bound, and `ProgrammeAccess` + two triggers enforce it; an administrator assigns programmes at `/admin/coordinators`. See the note below for what it assumed and what it left | **L** | — | `model/`, `db/migration/`, `service/*/impl/` |
| ✅ | **TX.22** | **The rest of what a координатор can reach was not programme-scoped.** TX.9 covered the договор and `/council/**`; `/reports/**` (годишни извештаи), `/students/**` (статус на студент) and `/review/**` showed every programme to every координатор. **Closed:** the three services take `(role, username)` on every method and ask `ProgrammeAccess`; V37 adds the database guard beside V26's and V35's status guards. `/calls/**` is конкурс-wide and stays unscoped — see the note | M | — | `service/progress/impl/`, `service/admission/impl/AdministrativeReviewServiceImpl`, `web/progress/` |
| ✅ | **TX.10** | **`application.status` could drift apart from the records that describe it.** `eligibility_outcome` and `doctoral_student` were both written beside a status change and then never re-checked, so an out-of-band edit desynced them: an application could be missing from *both* `/council/queue` and `/council/decided`, or appear in both at once. **Done (V38), the same reading A as TX.8:** the disagreeing state is refused at COMMIT; the совет's decision is withdrawn explicitly by `SYSTEM_ADMIN` at `/admin/applications` (“Повторно отвори академска проверка”), and `ENROLLED` now always has its досие. See the note | M | — | `db/migration/`, `service/*/impl/` |
| ✅ | **TX.11** | **A конкурс's lifecycle cannot be stepped back, at all.** V15 permits four forward steps and carries no `app.admin_override` hatch, so undoing an accidental archive needs `ALTER TABLE ... DISABLE TRIGGER`. Hit for real on 2026-09-03. **Done (V51), reading C of `open-regulatory-questions.md` #7 — an assumption:** `SYSTEM_ADMIN` takes `ARCHIVED → CLOSED` or `CLOSED → ACTIVE` back at `/admin/calls`, one step at a time, reason required, through the override; nothing returns to `PUBLISHED` or `DRAFT`. `call_status_change` now records every step, forward and back. See the note | M | — | `db/migration/`, `service/*/impl/`, `web/common/call/` |
| ✅ | **TX.12** | **`prior_education` has no database guard at all.** The DRAFT-only rule for adding, editing and deleting a prior study lives solely in `CandidateApplicationServiceImpl.requireDraft` — the table has only a touch trigger. These rows are what U1 and U2 are computed from (Art. 21), so editing one after submission rewrites the basis of a decision | M | — | `db/migration/`, `service/*/impl/` |
| ✅ | **TX.13** | **Lost updates.** Only `Call` has `@Version`; Hibernate writes every column on UPDATE, so two edits of the same `Application` or `DoctoralAnnualReport` (mentor feedback vs. a student's draft save) silently overwrite each other | M | — | `model/` |
| ✅ | **TX.14** | **Subject-selection race.** `SubjectEnrolmentServiceImpl.addCourse` checks the upper bounds in Java and V25's trigger takes no lock, so two concurrent adds can give one teacher three electives. Capacity (V3) is safe — it locks `FOR UPDATE` | S | — | `db/migration/` |
| ✅ | **TX.15** | **An appeal-admitted candidate has no rank on the конечна листа.** `FinalListServiceImpl.getRankFromEntries` reads only `PRELIMINARY_ADMITTED`, so rank is NULL for anyone admitted on appeal. Needs a reading of Art. 26(2)/29 first: rank must be inherited, never invented | M | — | `service/*/impl/` |
| ✅ | **TX.16** | **`application_code` is `VARCHAR(16)`** while the generated code is `<programme>-YYYY-XXXXXX`: a programme code of 5+ characters makes every submission fail as "transition rejected" | S | — | `db/migration/` |
| ✅ | **TX.17** | **Deleting an annual report with conferences fails** (latent — nothing deletes reports yet). V26's `guard_conference_report_editable` reads the parent's status during the cascade, finds no row, and raises | S | — | `db/migration/` |
| ✅ | **TX.7** | **Make the mentor's consent screen readable.** One flat row per candidate with a stage dropdown, and a second table of recorded consents that does not say *whose* they are. **Done:** grouped into “awaiting your consent” and the rest; each candidate's row carries both of their consents (granted/refused and date); the stage is derived from the status (`MentorCandidateRow`), so the dropdown and the anonymous table are gone. See the note | M | — | `web/enrollment/mentor/`, `templates/mentor/` |
| ✅ | **TX.18** | **Art. 20(4)'s five months is hardcoded.** `call_published_5_months_ck` (V1) writes `INTERVAL '5 months'` into the CHECK, while every other legal number (ECTS, GPA, English level) is configured. Either move it to configuration like the rest, or record in `notes/conventions.md` §4 why a universal Правилник number is the exception. **Done — kept in the schema, the reason recorded in `conventions.md` §4 (invariant 7):** it is a rule every конкурс obeys, not a condition a конкурс publishes; a per-конкурс value could only weaken it; and it changes only with the Правилник, which is a migration | S | — | `db/migration/`, `docs/notes/` |
| ✅ | **TX.19** | **The конкурс has no English version.** Art. 20(1): *„Конкурсот треба да биде објавен и на англиски јазик“*. `call` has `name_en`, but `admission_conditions`, `selection_criteria`, `other_elements` and the programme texts are one language only, and `/open-calls` shows them as entered. **Done (V50 + V52):** an English column beside each of the six texts; publication is refused until every text filled in Macedonian has its English (the service lists what is missing, `call_english_version_tg` is the rule); `/open-calls` follows the page language, falling back to Macedonian for a конкурс published before V50 + V52. See the note | M | — | `db/migration/`, `web/common/call/`, `templates/call/` |
| ✅ | **TX.20** | **No рок for deciding a приговор.** Art. 30 puts the deadline *„за одлучување по приговори“* in the конкурс; `call` has the filing рок (`appeal_deadline`) but none for the совет's ruling. `final_list_date` bounds it only implicitly. Decide whether a sixth deadline is needed, or whether `final_list_date` is that deadline and say so. **Done (V46 + V53): a sixth рок**, `call.appeal_decision_deadline`, between the filing рок and the конечна листа; required for every new конкурс, frozen at publication, and shown in the совет's inbox with overdue приговори flagged — not enforced against the decision. See the note | S | — | `db/migration/` |
| ✅ | **TX.21** | **The mentor's yearly report (Art. 47(1); #14 said 45) is not modelled**, and V26's report is authored and approved by different actors than any article names. **Read `open-regulatory-questions.md` #14 first**. **Done (V54): the mentor's report**, `mentor_report` — written by the student's own mentor, submitted to the совет (final, nobody approves it), at least one a year; the совет's `/council/mentor-reports` shows who has none. V26 is untouched: whether it stays is #14's open half. See the note | M | #14 | `db/migration/`, `service/`, `web/progress/` |

**⚠️ Notes**
- **TX.1 edits `messages*.properties`, the highest-collision file on the project.** Add keys
  to **all three** bundles (`messages`, `messages_en`, `messages_mk`) — they are currently
  key-complete with no drift, and it's worth keeping that true.
- **TX.6 — what "editable" has to mean, and where it stops.** Two separate things:
  - **The конкурс itself.** `AdminController` can edit and force-status an *application*, but
    there is no equivalent for a конкурс: once created, only `CallController`'s own screens
    touch it. A typo in `name`, `organizerUnit` or `selectionCriteria` currently has no fix
    in the UI.
  - **The рокови, while `DRAFT`.** All five live on `call` (V1) and are fixed at creation.
    While the конкурс is `DRAFT` nothing depends on them — it is unpublished, no application
    can exist against it — so editing them is free. **After `PUBLISHED` it is not**, and the
    task must not quietly allow it: Art. 20(5) requires the рокови to be *in* the published
    конкурс, candidates rely on them, and V16/V17 enforce two of them. Gate the edit on
    `status = 'DRAFT'`, in the database as well as the screen.
  - `call_deadline_order_ck` (V1) still applies to any edit — the five must stay in order —
    and so does Art. 20(4) via `call_published_5_months_ck`. Expect the DB to refuse an
    out-of-order set; surface that as a message rather than a raw error (see **TX.3**).
  - Open question this brushes against: **#3 in `open-regulatory-questions.md`** — what
    "верзионирање на конкурсот" means. Editing a *published* конкурс is exactly the case that
    question is about, which is another reason to keep this task to `DRAFT` only.
- **TX.9 is done, and it took four decisions worth knowing about.** All four are assumptions,
  written up under **#4** in `open-regulatory-questions.md`; each is cheap to reverse.
  - **Which roles are bound to a programme is data, not code** — `actor_role.programme_scoped`,
    `TRUE` for `COORDINATOR` only. The Совет на студиска програма is per programme by its own
    name, but one `sovet` account stands in for every совет today, so scoping it now would
    lock the demo out. When per-programme совет accounts exist it is one `UPDATE` plus their
    assignments — no trigger and no Java changes. No role is named in `ProgrammeAccess`.
  - **Deny by default, and nothing was backfilled.** A координатор with no assignment sees
    empty queues and is refused everything else. **After deploying V36 on an existing
    database, assign programmes at `/admin/coordinators`** or the coordinators are locked
    out. A fresh `dev` seed gives `koordinator` both programmes.
  - **Many-to-many.** One account may hold several programmes and a programme several
    accounts. Neither source says "exactly one".
  - **The role-switching demo account is not scoped** (`can_act_as_any_role`, V10).
  - **Where it is enforced.** The services filter lists and refuse a single record with
    `AccessDeniedException` (403). The database refuses it again where it can see the actor:
    a status change (`application_programme_scope_tg`) and a signature
    (`scs_programme_scope_tg`). It **cannot** see the actor on three writes — saving an
    assessment, publishing a formed листа, withdrawing a signature — so there the service is
    the only guard. Removing an assignment is not audited; granting one records who and when.
  - **TX.22 finished the job** for `/reports`, `/students` and `/review` (V37). Two things it
    could not put in the database, because the row carries no acting role: granting an
    extension of the рок and opening a document by id — the service is the only guard for
    both. And one thing it left on purpose: **`/calls/**`**. A конкурс spans every programme,
    so there is no single programme to check a координатор against; whether a координатор
    should configure *another programme's* places, mentors and documents on a shared конкурс
    is a real question, but it is RC.1's neighbour, not a missing filter.
  - **It does not touch RC.1.** Whether the координатор should hold the совет's transitions
    at all is that task; this one only narrows *which programme* they hold them on.
- **TX.10 is done (V38). What it decided, and what it left.**
  - **Refuse, never repair.** Reading A of #5, as TX.8: a status dropdown that silently erased
    the совет's decision would destroy the record of who decided what. So the force-status
    tool is refused, with a message naming the way out, when it would move a decided
    application back to or before the gate, make one `ELIGIBLE`/`RANKED`/`INELIGIBLE`
    against or without the recorded decision, or set `ENROLLED` with no досие.
  - **The explicit undo** is `AdminService.reopenAcademicReview`: back to
    `UNDER_ACADEMIC_REVIEW`, outcome cleared, reason required, the withdrawn outcome and who
    recorded it written into the audit note. The five per-condition rows are kept.
  - **The checks run at COMMIT** (deferred constraint triggers), because both pairs are
    written by two statements in one transaction. A consequence worth knowing when writing a
    test or a psql one-liner: a lone `UPDATE … SET status = 'ENROLLED'` now fails when it
    commits, not when it runs — and `@Transactional` tests that roll back never see it.
  - **Not covered:** statuses from `PRELIMINARY_ACCEPTED` on carry no rule about the outcome
    (an accepted appeal legitimately arrives there with an `INELIGIBLE` outcome or none), and
    rows INSERTed directly at a late status are not checked until something changes them.
    The third instance of the pattern — a mentor consent withdrawn after the transition that
    needed it (`regulations-audit.md`) — is not this task's and is still open.
  - **A database that already drifted is not migrated**, only stopped from drifting further:
    such a row is refused on its next status change until it is repaired (reopen, or force it
    to a status its records support).
  - The original analysis is kept below.
- **TX.10 — the pattern, now seen three times.** Every one of these is the same shape: a guard
  checks a condition *at the moment of writing* and nothing re-checks it afterwards, so a
  later out-of-band change leaves two records disagreeing.
  - `doctoral_student` survived its application leaving `ENROLLED` (**TX.8**, closed by V34).
    The reverse is still open: the override can force a status to `ENROLLED` without opening
    a досие.
  - `application.eligibility_outcome` survives its application leaving `ELIGIBLE`/`INELIGIBLE`,
    and can equally be cleared while the status stays — found by exactly that, when the two
    council screens key on different columns (`status` for the queue,
    `eligibility_outcome` for the decided list) and an application fell through both.
  - The `SYSTEM_ADMIN` override is the realistic way in for both, and it is audited — the
    force-status tool moves a status without touching anything written alongside it.
  - **Do not "fix" this by making the screens agree.** The screens are right to key on what
    they key on: the queue asks "is this at the gate", the decided list asks "did this gate
    rule". The defect is that the two can disagree at all. The fix is either a trigger that
    clears the dependent record when the status rewinds, or one that refuses the rewind — and
    which of those is correct is the same unanswered question as
    `open-regulatory-questions.md` #5.
- **TX.6 is done, and it took one decision worth knowing about.** The рокови are editable
  while `DRAFT` and frozen from publication for everyone, `SYSTEM_ADMIN` included (V33's
  `call_deadlines_draft_only_tg`, no override hatch). The administrator's correction at
  `/admin/calls` is **text only** — назив in both languages, организатор/единица, критериуми
  за селекција, други елементи — and it does work on a published конкурс, because that is
  the typo the coordinator's `DRAFT`-only screen cannot fix. Every field it changes is
  recorded in `call_correction` with the superseded text and the actor. That is an
  assumption, not settled law: it is written up under **#3** in
  `open-regulatory-questions.md`, and narrowing it to `DRAFT` is one `if` in
  `AdminServiceImpl.correctCall`.
- **TX.11 is done (V51). What it decided, and what it left.**
  - **Reading C of #7, an assumption.** Two steps may be taken back, `ARCHIVED → CLOSED` and
    `CLOSED → ACTIVE`, one at a time; never into `PUBLISHED` or `DRAFT`, so it stops at the
    same line as TX.6. Each is an override: `app.admin_override` plus a named actor and a
    reason, or `call_lifecycle_tg` refuses it, psql included. The only code path is
    `CallService.stepBack`, reached as `SYSTEM_ADMIN` through `AdminService.stepCallBack`
    (the lifecycle stays the one place that sets a конкурс's status — `ProjectRulesTest`).
  - **The history TX.6 said was missing.** `call_status_change` is written by a trigger on
    every status change, forward or back. A forward step records `app.actor_user` (which
    `CallService.advance` now always sets — its signature takes the actor) and falls back to
    the database session user for plain SQL, rather than refusing the fixtures that seed
    конкурси directly. A step back cannot be recorded without a reason
    (`call_status_change_reason_ck`). `/admin/calls` shows the history.
  - **Not covered:** a конкурс archived by hand before V51 has no history of that step, and
    the coordinator's own screen at `/calls/{id}` does not show the history yet.
- **TX.11 and TX.6 overlap; do them together.** (TX.6 went first — see above. What TX.11
  still needs is unchanged: `call_correction` records text, not lifecycle steps.) TX.6 wants a `DRAFT` конкурс's рокови
  editable, TX.11 wants a lifecycle step reversible. Both are "undo something about a
  конкурс", both stop at the same line — whether the конкурс has been published — and both
  need the same thing that does not exist yet: a **status history for `call`**. `application`
  has had one since V2 (`application_status_change`, actor + timestamp + reason); `call` has
  only `updated_at`, so there is nowhere to record who reversed what or why. Any answer to
  #7 other than "never" needs that table first.
- **TX.12 — why it was not just done.** Every other rule of this weight got a trigger
  (V17–V20), and this one should too. It was deliberately deferred rather than written
  blind: **the test seeds insert `prior_education` directly for applications already past
  DRAFT** (`AcademicReviewServiceTest` and the hand-run fixtures in
  `src/test/resources/db` both do), so a naive `BEFORE INSERT OR UPDATE OR DELETE` trigger
  breaks half the suite the moment it lands. Scoping it to UPDATE and DELETE covers the real
  risk — rewriting the basis of a decision — and leaves the seeds working; that is the
  version to write. Note it also makes `AcademicReviewServiceTest`'s
  "a_recorded_decision_is_shown_as_stored_even_if_the_data_changes_underneath_it" scenario
  impossible, so that test needs rewriting in the same change.
- **RC.18 is done for Art. 45 (V57). What it decided, and what it left.**
  - **The data is the elaborate's Табела 8.1**, seeded as reference data like V23: 46
    accredited mentors with their звање and the Одбор's решение. Three of them (Илиевска,
    П. Рибарски, Китановски) are not in Табела 7.1 and are added as professors. Табела 8.2
    (six pending requests) is not seeded: those people are not accredited yet.
  - **Two columns carry Art. 45(1):** `academic_rank` (FULL, ASSOCIATE, ASSISTANT) and
    `retired`. Employment *„во мирување“* is eligible at both ranks, so it has no column.
  - **Checked where the list is made:** `call_study_program_mentor_eligibility_tg` and
    `MentorServiceImpl.accredit` refuse a доцент or a retired вонреден професор, and the
    picker no longer offers them. A rank changed after the list is made is not re-checked.
  - **Left open.** A missing решение or звање is let through (open question #20). Art. 13(3)
    waits on #4: there is no раководител person to check. *„Од соодветната научна област“*
    has no data.
  - **Tests.** The four SQL scripts that seed their own mentors first delete V57's.
- **TX.21 is done (V54). What it decided, and what it left.**
  - **The article is 47(1), not 45.** `regulations.pdf` has the duty under Член 47 став 1;
    Art. 45 is who may be a mentor (RC.18). #14 is corrected.
  - **Only what Art. 47(1) says.** A new table, `mentor_report`, not a change to V26: the
    mentor is the author (the trigger checks it is the student's own —
    `application.proposed_mentor_id`), it is written (no submission without the evaluation),
    it goes to the совет, and *„најмалку еднаш во годината“* is a floor — any number a year,
    one draft at a time. Submitted, it is final: the article gives the совет no approval or
    send-back step, so none was invented, and V54 refuses any change or deletion.
  - **The совет reads it; the координатор does not.** `/council/mentor-reports` is
    `SP_COUNCIL` only, ahead of the wider `/council/**` rule. It lists every student enrolled
    by the end of the chosen year (from 1 October, DevDataSeeder's convention) and marks those
    with no report. The mentor writes at `/mentor/yearly-reports`.
  - **Kept.** ON DELETE RESTRICT from the досие and the mentor; `undoEnrollment` refuses a
    student with one, with its existing "has reports" reason.
  - **Left open.** Whether the student's report (V26) stays beside this is #14's open half.
    RC.7 (V74) keeps it and gives its final decision to the совет, as an assumption. A change of mentor (RC.16) will have
    to teach V54's trigger who the mentor is. Not seeded in the demo data.
- **TX.20 is done (V46 + V53). What it decided, and what it left.**
  - **A sixth рок, not `final_list_date`.** Art. 30 lists the рок *„за одлучување по
    приговори“* apart from the one *„за објавување на листите“*, so the конечна листа is only
    its upper bound. `call.appeal_decision_deadline` sits between them:
    `appeal_deadline < appeal_decision_deadline <= final_list_date`
    (`call_appeal_decision_deadline_ck`), and V33's freeze now covers it. V16's
    "no sixth column is missing" was wrong; its header is left as written, since a migration
    is history.
  - **Required for new конкурси, nullable in the schema.** `CallService.createCall` and
    `updateSchedule` refuse without it. A NULL — a конкурс from before V46 + V53, or one of the
    fixtures that INSERT a конкурс directly — means none was stated, and
    `Call.effectiveAppealDecisionDeadline()` then answers `final_list_date`, the bound there
    always was. Nothing was backfilled with a date nobody published.
  - **Flagged, not enforced.** The рок binds the совет, not the candidate: refusing a late
    decision would leave a приговор undecided, and Art. 28(3)'s конечна одлука would never
    come. `/appeals` shows each приговор's рок and marks the ones past it. Whether a missed рок
    should instead block the конечна листа is still for the professor (RC.9 asked the same).
  - **The date picker** is a day stricter than the schema at the конечна листа end: its chain
    assumes a day between neighbours, so it will not offer the конечна листа's own day, which
    V46 + V53 allows. Typing that date works.
- **TX.19 is done (V50 + V52). What it decided, and what it left.**
  - **Required, not optional.** Art. 20(1) says the конкурс *„треба да биде објавен и на
    англиски јазик“*, so the English is a publication rule, not a nicety: on
    `DRAFT → PUBLISHED`, every text filled in Macedonian — on the конкурс and on each
    programme — needs its English. An empty Macedonian text needs none. The coordinator's
    page lists what is missing before the button refuses (`CallService.missingEnglish`).
  - **Where the database checks it.** On the step into `PUBLISHED`, across the programmes,
    and on any later change to one of the конкурс's own texts past `DRAFT` — so the
    administrator's correction (TX.6, which now carries the English too) cannot remove it.
    UPDATE only, like V15's mentor-list rule, so fixtures that INSERT a published конкурс are
    untouched.
  - **Not migrated.** A конкурс published before V50 + V52 keeps no English: there is nothing true
    to backfill. `/open-calls` falls back to Macedonian for it, and its first correction must
    supply the English. A programme's texts changed in plain SQL after publication are not
    re-checked; the application edits them only while `DRAFT`.
  - **The назив.** `name_en` was already NOT NULL, but `createCall` copies the Macedonian
    name into it when left blank, so "has an English name" can still mean "has the Macedonian
    one twice". Left as it is; the English section shows it for the coordinator to fix.
- **TX.7 is done. One rule it had to choose.** The stage offered is derived, not picked:
  **INITIAL** while the application is before the прелиминарна листа (`DRAFT` … `RANKED`),
  **FINAL** at `FINAL_ACCEPTED`, and **nothing** anywhere else. So the screen no longer
  offers to change an INITIAL consent once `PRELIMINARY_ACCEPTED` has relied on it, or a
  FINAL one after `ENROLLED`. That is a UI rule only: `MentorServiceImpl.recordConsent` still
  accepts any stage at any status, and the open item in `regulations-audit.md` (a consent
  withdrawn after the transition that needed it) is unchanged. Inside its window a decision
  can still be changed, and only the opposite answer is offered. `APPEAL_SUBMITTED` gets no
  INITIAL action, because V3 does not gate the appeal path on it.
- **TX.7 — the concrete complaints**, from using the screen:
  - `templates/mentor/candidates.html` gives **every** candidate the same row: a stage
    dropdown (INITIAL/FINAL) plus Grant and Refuse. Nothing shows what has already been
    decided for *that* candidate, so the mentor cannot tell at a glance who still needs
    something. With more than a handful of candidates it is a wall of identical controls.
  - The **"Recorded consents" table below it has no candidate column at all** — it lists
    stage, granted and date, so a mentor with several candidates cannot tell which consent
    belongs to whom. That is the sharpest bug of the two and is a one-column fix.
  - The stage dropdown asks the mentor to know which stage is due. It is derivable: INITIAL
    is due while the application is pre-decision, FINAL only after `FINAL_ACCEPTED` (V3
    gates `ENROLLED` on it). Showing the *due* action per row beats offering both.
  - Worth grouping by state — awaiting my consent / decided — rather than one flat list.

### Hardening — before slice 8

> **Do these before A42.1.** The order matters: the tests that would catch a broken package move
> (H.3) land before the move (H.4), and the defect fixes (H.5) are written test-first on top of
> both. Branch as `feature/H<n>-…`. **H.4 needs a freeze** — no other branch open while it is
> in review, because it touches nearly every import.
>
> The defect fixes take migration numbers, so slice 8 starts at whatever is the next free
> number after H.5 — not at a number written down here.

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ✅ | **H.0** | **CI.** `.github/workflows/ci.yml` runs `./mvnw -B verify` on every PR and on `main`. Baseline on v2.2.0: 303 tests, all green, 43 s locally. Still to do by the repo owner: make the check *required* in `main`'s branch protection | S | — | `.github/workflows/` |
| ✅ | **H.1** | **Docs that stand on their own.** A tracked `docs/notes/conventions.md` with the glossary, the seven invariants, the per-cycle `просек` rule and the deliberate ambiguities — today they exist in no tracked file. Linked from `README.md`, `onboarding.md` and `STEP-BY-STEP.md` | M | — | `docs/` |
| ✅ | **H.2** | **Audit for missed bugs.** Click through the demo flow as all seven accounts; re-check the coverage appendix below against the Правилник and the spec, not against our notes; cite and review V26. Every finding becomes a TX row, and this file's "Last verified" is refreshed | M | — | `docs/TASKS.md` |
| ✅ | **H.3** | **Fail-fast tests.** (1) Render smoke test: every screen, every demo role, 200 and no `??key??`. (2) The three `messages*.properties` have identical keys. (3) Source guards: no `setStatus(` outside the transition service, no hardcoded `ActorRole` outside the two exceptions, no hardcoded flash text. (4) `SqlScriptTest` runs `src/test/resources/db/V*_tests.sql` in the build (four of the eight had rotted; fixed), and fails when a constraint or trigger is named by no test. (5) `V2_transition_matrix_tests.sql`: all 1274 status × status × role triples against `allowed_transition`. Done: `SmokeCrawlTest`, `ProjectRulesTest`, `SqlScriptTest` | L | — | `src/test/` |
| ✅ | **H.3b** | **Shrink `untested-constraints.txt`.** Every constraint and trigger checked by `SqlScriptTest` is now named by a test. The exception list is empty. | M | — | `src/test/resources/db/` |
| ✅ | **H.4** | **Section the packages.** Layer first, then section: `model/`, `repository/`, `service/`, `web/` each split into `common/`, `admission/`, `enrollment/`, `progress/` (and `activities/` for slice 8). Renames only, no logic. Templates stay where they are. Rewrite `onboarding.md` §2, whose "stay flat" rule this replaces | M | H.3 | `src/main/java/**`, `docs/notes/onboarding.md` |
| ✅ | **H.5** | **The unblocked defects, each test-first:** TX.16, TX.12, TX.14, TX.17, TX.13, TX.15, then TX.1 → TX.2 → TX.3. One PR per task or small groups. TX.15 reads Art. 26(2)/29 first — if they don't settle it, it is an open question, not a guess | L | H.3 | see each TX row |
| ✅ | **H.6** | **Close out.** Repeat the H.2 click-through, refresh this file, version 2.3.0 | S | H.5 | `pom.xml`, `docs/` |

### Regulatory compliance (RC): audit against the Правилник, 2026-11-29

> **Read [`notes/regulations-audit.md`](notes/regulations-audit.md) first.** It has the article, the code location, the effect and the fix for every row below. **P0 rows are things the system does today that the Правилник forbids, so fix them before new features.** ⚖️ means the professor's spec and the Правилник disagree. The fix follows the Правилник, but tell the professor in the PR. Every fix that touches a rule gets a new migration (never edit an applied one) plus a constraint test. Branch as `fix/RC.<n>-…`.

| ☐ | # | Task | Prio | Size | Blocked by | Files |
|---|---|---|---|---|---|---|
| ✅ | **RC.1** | ⚖️ **Take the Совет's powers back from the координатор.** V12 gave `COORDINATOR` every `SP_COUNCIL` edge (ranking, preliminary outcomes, appeal decisions), and `/council/**` admits it. Art. 11, 23(1), 27(2), 28(2)–(3): these are acts of the Совет, and the Правилник has no координатор. *Done:* V39 deletes V12's copies of T5–T9, T13, T14; `SecurityConfig` keeps the координатор off `decide` and `/council/programmes/**`; they keep the queue and "save". Tell the professor | P0 | M | — | `db/migration/`, `config/SecurityConfig`, `web/admission/council/` |
| ✅ | **RC.2** | **The dean's signature is affixed by the служба.** `SignatoryRole.forActor` maps `ADMIN_OFFICE`/`SYSTEM_ADMIN` → `DEAN`, but Art. 32(2) requires the декан. *Done (V42):* a `DEAN` actor and demo account `dekan`; only DEAN maps to the DEAN signature, and the database refuses one signed by any other account | P0 | M | — | `model/enumerations/SignatoryRole`, `service/enrollment/impl/EnrollmentServiceImpl`, `db/migration/` |
| ✅ | **RC.3** | **The шифра is shown next to the name to the служба, mentors and the enrollment screens.** Art. 26(3): it is known only to the candidate and the Совет. *Done:* one fragment, `fragments :: appCode`, shows it to CANDIDATE, SP_COUNCIL and SYSTEM_ADMIN and a name or `#id` to everyone else, on `review/*`, `council/queue|decided|eligibility`, `mentor/*` and `enrollment/*`. The board's screens show the code without a name, the published form, and stay. Controller tests assert it is absent | P0 | S | — | `templates/**` |
| ✅ | **RC.4** | **The per-teacher limit counts generic courses.** Art. 38(3) excludes them. Fix `SelectionRules` and replace V25's function in a new migration. Re-check rule 1's scope against the elaborate *Done (V41):* rule 2 counts KNI/INF only, in `SelectionRules` and the database. Rule 1 still counts the generic elective, the elaborate's literal wording; open question #17 | P0 | S | — | `subjects/`, `db/migration/` |
| ✅ | **RC.5** | **Enforce the Art. 34 structure and the Art. 74(1) cap.** Етика + Методологија + 1 generic + 5 advanced = 42 ECTS, checked at signing. At most 30 ECTS per semester, refused on add (Java + trigger). Numbers from configuration *Done (V41):* `study_program` carries the numbers (30 / 1 / 5). A pick over the cap or past the generic/advanced count is refused; signing needs both mandatory courses, the generic and the advanced ones | P0 | M | RC.4 | `service/enrollment/impl/SubjectEnrolmentServiceImpl`, `subjects/`, `db/migration/` |
| ✅ | **RC.6** | **A прелиминарна листа can be formed before the submission deadline.** Art. 26(1): "по завршувањето на Конкурсот". A later, in-time submission then lands on no list. *Done:* V40 refuses a preliminary list unless the конкурс is CLOSED or ARCHIVED, when no submission is accepted (V27); the service and the screen say so first. Closing before the рок is open question #16 | P0 | S | — | `service/admission/impl/AdmissionListServiceImpl`, `db/migration/` |
| 🟡 | **RC.7** | ⚖️ **The annual report: wrong author and recipient.** Art. 47(1): the mentor reports to the Совет at least yearly. V26 has the student write and the coordinator approve. Confirm the flow, then rebuild V26's hardcoded guard in V2 style. **Half done by TX.21 (V54):** the mentor's report to the совет now exists. **Built, waiting on the professor (V74):** the student's report stays, beside the mentor's; its final decision moves from the координатор to the совет, by analogy with Art. 41(3); V26's guard is rows in `annual_report_allowed_transition`, and reads `app.actor_*`. The координатор still reads `/reports`. Tick it when #14 is answered; a different answer is an `UPDATE` on those rows, given in V74's header | P1 | M | professor | `db/migration/`, `service/progress/impl/AnnualReportServiceImpl`, `web/progress/` |
| ✅ | **RC.8** | **The 7.50 exception is granted without its own conditions.** Art. 21: only if the Совет's extra conditions are met. Add `gpa_exception_conditions` (required when a floor is set) and an explicit council decision behind `MET_WITH_EXCEPTION` *Done:* V48 requires `gpa_exception_conditions` with any `gpa_min_exception` (new and edited rows; older ones are not judged retroactively); the public конкурс shows them. U2 in the exception band is PENDING until the совет decides those conditions on the academic-review form (`gpaException`, like U4): approved gives MET_WITH_EXCEPTION, refused gives NOT_MET | P1 | M | — | `eligibility/`, `db/migration/`, `web/admission/council/` |
| ✅ | **RC.9** | **No deadline for deciding appeals.** Art. 30 names one. Add `call.appeal_decision_deadline` with the order check, and flag overdue appeals in the inbox *Done:* V46 adds `call.appeal_decision_deadline` with the order check (`appeal_deadline < it <= final_list_date`); the конкурс form asks for it and the public page shows it. Soft, as decided: the appeals inbox flags overdue ones, and deciding late stays possible | P1 | S | — | `db/migration/`, `web/common/call/`, `web/admission/appeals/` |
| ✅ | **RC.10** | **A mentor's consent can be withdrawn after it took effect.** Freeze INITIAL from `PRELIMINARY_ACCEPTED` and FINAL from `ENROLLED` (Art. 31). Decide whether the signed document (`document_ref`) is required *Done:* V43 freezes the INITIAL consent from PRELIMINARY_ACCEPTED and the FINAL one from ENROLLED (decision, mentor, stage; the note and document stay editable). Whether the signed document is required is open question #18 | P1 | S | — | `db/migration/`, `service/admission/impl/MentorServiceImpl` |
| ✅ | **RC.11** | **The student types their own матичен број.** Art. 89: the unit's служба keeps the матична книга. Move the assignment to `ADMIN_OFFICE`; the student only confirms enrollment *Done:* V45 assigns the number when the досие is inserted (`<programme>-<year>-<sequence>`, a placeholder format); the candidate only confirms enrollment | P1 | S | — | `service/enrollment/impl/EnrollmentServiceImpl`, `web/enrollment/enrollment/` |
| ✅ | **RC.12** | **The mentor list can change any time and is never confirmed by the Стручен совет.** Art. 46(2): additions only within the application period. Art. 8: board confirmation. Refuse withdrawing a mentor a submitted application proposes *Done:* V47: after a published конкурс's рок за пријавување, mentors and places are no longer added (cuts stay possible); a mentor proposed by an application still in the procedure cannot be withdrawn; the Стручен совет confirms each programme's list on its board screen, publication requires it, and a change to a DRAFT's list undoes it | P1 | M | — | `service/admission/impl/MentorServiceImpl`, `db/migration/`, `web/common/call/` |
| ✅ | **RC.13** | **Subjects can be swapped freely after enrollment.** Art. 37(3)–(4): a request plus a Совет decision. After `ENROLLED`, withdrawing a signature goes through a recorded, council-approved change *Done:* V44 refuses withdrawing a subject's signature once the student is ENROLLED; a selection never signed can still be completed. The молба flow is RC.13b | P1 | M | — | `service/enrollment/impl/SubjectEnrolmentServiceImpl`, `db/migration/` |
| ✅ | **RC.13b** | **The молба for changing subjects after enrollment** (Art. 37(3)–(4)). The student (`/my/subject-changes`) or mentor (`/mentor/candidates/{id}/subject-changes`) names the subjects to drop and add. `SP_COUNCIL` decides at `/council/subject-changes`. With V67 the mentor applies the exact approved change in one transaction, and the request records when and by whom it was applied. Who files and the fee are open question #21 | P1 | M | RC.13 | `db/migration/`, `service/enrollment/`, `web/enrollment/` |
| ✅ | **RC.14** | **One full mentor blocks the whole прелиминарна листа.** V65 serializes preliminary-list builds and capacity decisions within a конкурс. A candidate whose mentor is full, or who has none, goes to the rejected list with `NO_MENTOR_CAPACITY` and the next ranked candidate is considered. Confirm the reading in open question #22 with the professor | P1 | M | professor | `service/admission/impl/AdmissionListServiceImpl` |
| 🟡 | **RC.15** | **The student status lifecycle.** Art. 76 (6 years + up to 2), 77–78 мирување (clock stops), 79 прекин, 86 престанок. **Built (V35, `/students/**`):** four statuses on the досие, мирување periods, extensions, history, the рок computed. **Built (V75):** `/students` points at files that need a check (рок passed or near, мирување not reactivated in 15 days, no new semester for more than three semesters), a мирување may record until when it was granted, and an ended status frees the mentor's place (86(2)). Nothing ends a status by itself, on purpose: an ending cannot be undone. **Left:** 77(5)–(6) and 79(2), another student in the place of one on hold or interrupted, go with the change of mentor (RC.16); the assumptions wait on `open-regulatory-questions.md` #15 | P2 | L | design | `model/`, `db/migration/`, `service/` |
| ☐ | **RC.16** | **Mentor appointment, change and comentor are missing.** Art. 11, 47(2)–(5) (comentor at most 3 students), 48 (change procedure). Today the mentor is `proposed_mentor_id` forever. Also Art. 77(5)–(6) and 79(2): the совет lets a mentor take a new student in the place of one on hold or interrupted, who may need another mentor on return (from RC.15). **Design proposal:** [`notes/rc16-mentor-design.md`](notes/rc16-mentor-design.md), awaiting approval; its slice RC.16a changes no behaviour and goes first | P2 | L | design | `model/`, `db/migration/`, `web/admission/council/` |
| 🟡 | **RC.17** | **Earned credits and grades are missing.** Needed for Art. 50 (60 ECTS before the topic), 62 (154 ECTS before the thesis) and 74(2) (re-enrol failed subjects). Every later gate depends on it. Design: [`notes/rc17-credits-design.md`](notes/rc17-credits-design.md). **Built (V82), slice RC.17b:** `course_attempt` per signed subject, grades 6–10, recorded by the служба at `/records/{id}` (a row in `student_record_keeper`), one pass per course, a failed course enrolled again in a later semester, a decided attempt frozen. Its readings of Q1, Q2, Q15 and Q18 are `open-regulatory-questions.md` #29. RC.17a and RC.17c–g remain | P2 | L | design | `model/`, `db/migration/` |
| 🟡 | **RC.18** | **Mentor eligibility is not checked.** Art. 45: ред./вонр. професор accredited by the Одбор. Art. 13(3): the раководител is an accredited mentor. **Art. 45 done (V57):** `professor.academic_rank` and `retired`, the Одбор's решение on `mentor`, Табела 8.1 seeded as the 46 accredited mentors; a доцент or a retired вонреден професор cannot be put on a конкурс's list. **Not built:** Art. 13(3), because the раководител is a role and not a person (#4). See the note | P2 | S | — | `model/common/Professor`, `service/admission/impl/MentorServiceImpl` |
| ✅ | **RC.19** | **The конкурс has no English version beyond its title** (Art. 20(1)) *Done (also as TX.19; merged as V50 + V52):* V50 adds an English twin of every Art. 20(5) text (`call` and `call_study_program`, `*_en`), edited on the конкурс and programme screens. Publication requires the English for every text stated in Macedonian; `/open-calls?lang=en` shows it (`fragments :: localized`) | P2 | M | — | `db/migration/`, `web/common/call/`, `templates/` |
| ✅ | **RC.20** | **Mentor capacity across programmes** (Art. 20(3)). V64 counts occupancy across the конкурс. V65 enforces one common quota per mentor per конкурс and lets candidates keep an occupied place as they advance to final acceptance or enrollment. Confirm the reading in open question #22 with the professor | P2 | S | professor | `db/migration/` |
| ✅ | **RC.21** | **The admin override can reopen final decisions without a reason** (Art. 28(3), 29(3)). Require a reason, or an explicit `app.admin_override`, for moves out of final statuses *Done:* V49 requires a written reason (at least 10 characters, in the audit note) when SYSTEM_ADMIN moves an application out of FINAL_ACCEPTED, FINAL_REJECTED or ENROLLED; the admin screen asks for it. FINAL_ACCEPTED -> ENROLLED is exempt: it carries the decision out | P2 | S | — | `db/migration/`, `service/common/impl/AdminServiceImpl` |

**⚠️ Notes**
- **RC.1 contradicts V12 on purpose.** V12 permitted both roles until real use showed who does the work. The Правилник answers that question without waiting for usage data. Tell the professor, and record the outcome under #4 in `open-regulatory-questions.md`.
- **RC.15–RC.17 are modules, not fixes.** Don't start them before the design is agreed. They change `doctoral_student`, which A42.0d and slice 8 also touch.
- **RC.3 is the quickest legal fix.** It is templates only, but it touches several screens other people own; announce it in the group chat.

### Student self-service: progress, payments and reminders (Jira PSF-77)

What a doctoral student can answer from their own account: what have I completed, what have I
paid, what do I still have to do. The служба keeps the records behind it at `/records`; the
student reads them at `/my/**`.

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ✅ | **SS.1** | **Payments** (PSF-74). The служба records a payment once it has confirmed it; the student reads their own history at `/my/payments`, most recent first. *Done (V81):* `student_payment`, recorded only by a role in `student_record_keeper` (seeded `ADMIN_OFFICE`), stamped with the account and never edited except through `app.admin_override`. The fee schedule is not a payment. Assumption, `open-regulatory-questions.md` #28 | S | – | `db/migration/`, `web/enrollment/` |
| ✅ | **SS.2** | **My studies** (PSF-72). One page, `/my/studies`, with the signed courses (grade once passed, "enrolled again" after a failure) and every Art. 42 activity of the programme (passed, in progress, not passed, not started), each linking to its submission. *Done:* earned ECTS count only a passed course (V82, RC.17b) and a PASSED activity, the pass if there were several attempts. A reviewed seminar still awaiting its outcome earns nothing. Research, mobility, publications and the thesis are not recorded yet (RC.17c–d), and the page says so | S | RC.17b | `web/enrollment/`, `templates/candidate/` |
| ✅ | **SS.3** | **Homepage reminders** (PSF-75), in the student's card next to the conference and seminar notices. *Done:* a semester's tuition with no confirmed payment (SS.1), and a course not completed and not enrolled again (RC.17b, Art. 74(2)). Each disappears once the служба records the payment or the re-enrolment, names its semester or course, links to where it is done, and is shown only to the student, never to the mentor. No due date is shown because none is recorded, and exam registration is not modelled: `open-regulatory-questions.md` #30 | S | SS.1, RC.17b | `web/common/`, `templates/home.html` |

### Slice 8 — Art. 42: докторски семинари и годишни конференции

> **Not started.** Two seminars (semesters III, V; 3 ECTS each) and three annual conferences
> (II, IV, VI; 4 ECTS each), 18 ECTS in all.
>
> **Read first:**
> - Art. 42 in `regulations.pdf`.
> - [`notes/seminars-conferences-summary.md`](notes/seminars-conferences-summary.md): what to build, and why.
> - [`notes/seminars-conferences-tasks.md`](notes/seminars-conferences-tasks.md): the ground rules, the decisions to confirm, and the e-mail proposal behind the rows below.
>
> Open questions **#9–#13** and **#24–#27** in `open-regulatory-questions.md` belong to this slice. The slice's
> glossary terms are in [`notes/conventions.md`](notes/conventions.md) §2.
>
> **Two rules that shape every task.** (1) Status machines copy **V2**: edges are rows, and the
> guard reads `app.actor_*`. Do not copy V26's hardcoded trigger. (2) V26's
> `student_conference_participation` covers *external* conferences. Do **not** extend it.
>
> **Order.** The rows are in the order to build them; `Step` is that order. Fix **RC.1–RC.6 first**. RC.1
> in particular changes who may approve a commission (A42.3c), and only A42.0a / A42.0b can usefully
> run before it. Rows with the same step number can run in parallel. **Conferences (steps 15–18)
> come before the seminar review loop (steps 19–23):** КОНФ-1 has no prerequisite, so students meet it
> first (semester II), and once commissions exist it runs end to end without the review loop.
>
> **Branch** as `feature/A42.<n>-…` off `develop`. **Migrations** take the next free number when the task starts (V33 at v2.3.0), so they follow build order; each cites its article, docx
> section or diagram. **With every task**, not as a separate step: strings go in all three
> `messages*` bundles (no hardcoded flash messages, see TX.1), every DB rule gets a constraint test,
> and every new controller gets a `@WebMvcTest`.

| ☐ | Step | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|---|
| ✅ | 1 | **A42.0a** | **Glossary terms.** `ActivityDefinition`, `ActivityEvent`, `ActivitySubmission`, `Commission`, `CommissionMember`, `ActivityKind` (SEMINAR / CONFERENCE), записник → `minutes`, рецензија → `review`, O9-ПДС / O10-СТ / O11-ГК / O12, each with its Macedonian source term. H.1 already put most of these in `conventions.md` §2; the form codes were what was left. **Done:** §2 has a table of the four forms with their titles and code terms (`O9_PDS`, `O10_ST`, `O11_GK`, `O12`), and рецензија and записник are separate rows, because Art. 42 gives one to seminars and the other to conferences | S | — | project glossary |
| ✅ | 1 | **A42.0b** | **File the new open questions** (summary §9) in `open-regulatory-questions.md`: seminar записник vs. рецензија, where the seminar presentation happens, late submissions after the deadline, and the scope of the docx §2.3 simplification. **Done:** #24–#27, each with the reading encoded now and what changes if it is wrong | S | — | `docs/notes/` |
| ✅ | 2 | **A42.1a** | **`activity_definition` and its seed.** Programme, kind, ordinal, semester, ECTS, `min_pages` (NULL for conferences), `notice_days_min`, `presentation_minutes`, `prerequisite_definition_id`. Five rows per programme: КОНФ-1 (II, 4), СЕМ-1 (III, 3, > 5 pages), КОНФ-2 (IV, 4, needs СЕМ-1), СЕМ-2 (V, 3, > 10 pages), КОНФ-3 (VI, 4, needs СЕМ-2). Entity + repository. **Done (V58):** a new programme gets the five rows from `study_program_activity_defaults_tg`; the existing ones are seeded by the migration | M | RC.1–RC.6 | `db/migration/`, `model/` |
| ✅ | 3 | **A42.1b** | **`activity_event` and its lifecycle.** Definition, academic year, submission deadline, `held_on`, venue, school representative (FK `app_user`, `DOCTORAL_BOARD`), status. **DRAFT → OPEN → CLOSED → SCHEDULED → PUBLISHED → HELD → ARCHIVED** as transition rows, plus a status history. A seminar event may skip SCHEDULED / PUBLISHED (no publication deadline is prescribed for it). **Done (V59):** edges are rows keyed on role and kind (COORDINATOR and SP_COUNCIL, scoped to their programmes); the guard also requires a future deadline to OPEN, date and representative to SCHEDULE, date and venue to PUBLISH; `ActivityEventTransitionService` is the funnel | M | A42.1a | `db/migration/`, `model/` |
| ✅ | 4 | **A42.1c** | **The 7-day notice trigger (V70)** (Art. 42(4)). Refuses `→ PUBLISHED` when `held_on - now() < notice_days_min`, and rejects a later `held_on` change that would break it | S | A42.1b | `db/migration/` |
| ✅ | 4 | **A42.0c** | **Demo data.** An enrolled doctoral student and two extra professors (for 3-member commissions) in `DevDataSeeder`; reuse `mentor`, `koordinator`, `sovet`, `strucen`. **Done:** `student` (Марко, enrolled through the real consent, договор and confirmation), `mentor2` / `mentor3` from Табела 8.1, a КОНФ-1 OPEN and a СЕМ-1 in DRAFT for KNI | S | A42.1a | `config/DevDataSeeder` |
| ✅ | 5 | **A42.1d** | **Coordinator screens `/activities/**`.** Definitions (read-only); create an event and edit it while DRAFT; step the lifecycle (open with a deadline, close, record the school's date and representative, publish, mark held, archive). **Done:** `/activities` for COORDINATOR and SP_COUNCIL, scoped to their programmes; the step buttons are the edge rows the acting role holds. The event's page also shows its e-mails (A42.8f) | M | A42.1b | `web/activities/`, `templates/` |
| ✅ | 6 | **A42.2a** | **`activity_submission` schema.** Student, event, title, status, agenda position, `prerequisite_submission_id`. V2-style status lookup and `activity_allowed_transition` keyed on kind (`windowed`, `requires_reason`, `member_only`), plus an audit table. Statuses (confirmed 2026-12-13): **seminar** DRAFT → SUBMITTED ⇄ RETURNED → ACCEPTED → UNDER_REVIEW ⇄ CHANGES_REQUESTED → REVIEWED → PASSED; **conference** DRAFT → SUBMITTED ⇄ RETURNED → ACCEPTED → PASSED / NOT_PASSED; WITHDRAWN from any non-final state. **Done (V60):** only the student's and the organiser's edges are seeded; a `member_only` edge is refused until A42.3 replaces the guard with the commission check | M | A42.1b | `db/migration/`, `model/` |
| ✅ | 7 | **A42.2b** | **The submission guard.** Only while the event is OPEN; page count above `min_pages` (Art. 42(2)); prerequisite: КОНФ-2 / КОНФ-3 need a REVIEWED-or-PASSED submission of the prerequisite seminar by the **same student**, and the presented paper links to it (D6, D11); reason when `requires_reason`. The semester check is added later by A42.0d. V66 enforces one live submission per student and obligation across events, including concurrent submissions. NOT_PASSED and WITHDRAWN allow a retake (A42.5d) | M | A42.2a | `db/migration/` |
| ✅ | 7 | **A42.2c** | **Versioned uploads** through `DocumentStorage`: each resubmission is a new version, and older ones are kept. New document types: O9-ПДС, O11-ГК, seminar paper, conference paper, presentation. **Done (V62):** the types are their own lookup `activity_document_type` (V5's `document_type` is the admission checklist); the database numbers each version and refuses changing or removing one; the student uploads while the submission is DRAFT, RETURNED or CHANGES_REQUESTED. Which documents a submission needs is checked at intake, not enforced | M | A42.2a | `service/`, `db/migration/` |
| ✅ | 8 | **A42.2e** | **Coordinator intake (diagram A.1).** Per-event inbox: check the documents, **return with a reason** or **accept**; order accepted conference submissions into the agenda. **Done:** `/activities/events/{id}/intake`; an accepted conference talk joins the end of the agenda and moves up or down (the position's UNIQUE is deferred, so two swap in one transaction); the reason is the status change's note, which the student reads. A return also e-mails the student (A42.8e) | M | A42.2b | `web/activities/` |
| ✅ | 8 | **A42.2d** | **Student screen `/my/activities`.** The five obligations with state and ECTS; fill and submit O9-ПДС / O11-ГК; for КОНФ-2/3 the reviewed seminar paper is preselected; see return reasons, correct, resubmit; withdraw. **Done:** `/my/activities` (CANDIDATE, own досие only); ECTS earned counts PASSED obligations; a withdrawn or not-passed one can be applied for again. The demo seeds Марко's КОНФ-1 as SUBMITTED | M | A42.2b, A42.2c | `web/candidate/`, `templates/` |
| ✅ | 9 | **A42.2f** | **Printable O12**: after CLOSED, the list of registered students in print CSS, for the школа за докторски студии. **Done:** `/activities/events/{id}/o12`, linked from the event's page for a conference that is CLOSED or later. It lists the accepted applications in agenda order (name, матичен број, mentor, title) and warns on screen, not on paper, about applications not checked yet. The sources name the form but do not contain its template, so the columns are ours (#27) | S | A42.2e | `templates/` |
| ✅ | 9 | **A42.1e** | **Home announcements** (diagram A.1 note). While an event is OPEN, each enrolled student with that obligation, and their mentor, sees it with the deadline. Published conference participants and their mentors also get an agenda link. Public seminar notices and anonymous published admission lists appear on the home page | S | A42.1d, A42.2a | `templates/home.html` |
| ✅ | 9 | **A42.1f** | **Public agenda `/conferences`.** PUBLISHED and HELD events: date, venue, participants in order, paper titles. No login. The home page highlights upcoming conferences in the last ten days | S | A42.2e | `web/`, `config/SecurityConfig` |
| 🟡 | 10 | **A42.3a** | **`commission` and `commission_member`.** One per seminar submission, and one per conference **per candidate**, since the mentor differs (confirm). Members are FKs to `app_user`; proposal and approval status with actor and time **Built (V77):** one commission per `activity_submission` (so per candidate at a conference, **provisional**); actor, role and time of the proposal and approval, and a `commission_status_change` history. **Waiting on:** confirmation of one commission per candidate (`seminars-conferences-tasks.md`, Decisions to confirm) | M | A42.2a | `db/migration/`, `model/` |
| 🟡 | 11 | **A42.3d** | **`member_only` edges** require the acting role and membership of the submission's APPROVED commission (V77). Membership replaces the programme check (**provisional**). V78 uses this for conference outcomes. Seminar review remains open under A42.4. **Waiting on** confirmation of the membership reading | S | A42.3a | `db/migration/` |
| 🟡 | 11 | **A42.3b** | **Composition triggers.** Exactly 3 members. **Seminar:** includes the student's mentor (the other two are "as a rule", so warn, don't refuse). **Conference** (strict, Art. 42(4)): one `DOCTORAL_BOARD` member, the раководител / кораководител (`COORDINATOR` stands in, #4), and the student's mentor **Built (V77):** `commission_composition_issues()` lists what is missing and the guard refuses on it when the commission leaves DRAFT; the conference board member must be the event's school representative (**provisional**). The narrower-field rule is not checked, since no field is recorded: the screen shows a fixed reminder whenever a seminar commission has three members. SYSTEM_ADMIN and role-switching accounts cannot sit (V10). **Waiting on:** confirmation of the school-representative and mentor readings | M | A42.3a | `db/migration/` |
| 🟡 | 12 | **A42.3c** | **Proposal and approval (#9).** `MENTOR` or `SP_COUNCIL` proposes a seminar commission. **Only `SP_COUNCIL` approves** (Art. 42(2): *„определена од советот“*; not `COORDINATOR`, see RC.1). Rows in the transition table. Approval moves the submission ACCEPTED → UNDER_REVIEW **Built (V77):** plus a council return with a reason; a conference commission is assembled by `COORDINATOR` without approval. Both are **provisional** (#9, not confirmed). Any `SP_COUNCIL` account proposes, returns and approves for every programme, because V36 does not scope the council. **Waiting on:** #9, including the council's scope | M | A42.3b, RC.1 | `db/migration/` |
| ✅ | 13 | **A42.3e** | **Commission screens.** Mentor or Совет proposes, the Совет approves; for conferences the coordinator assembles the commission once the school names its representative **Done:** `/commissions` (list and detail), linked from the intake and the nav | M | A42.3c | `web/`, `templates/` |
| 🟡 | 14 | **A42.5a** | **Conference outcome and signatures.** Per candidate on a HELD event: PASSED (ОСВОЕНИ ЕКТС) or NOT_PASSED (НЕОСВОЕНИ ЕКТС), needing all 3 signatures. A partial `UNIQUE` allows one PASSED per student per definition and any number of NOT_PASSED attempts (#11) **Built (V78):** `conference_outcome`, `conference_outcome_signature` and the `conference_outcome_change` audit. A member of the approved commission records the outcome; who may is the member_only edges ACCEPTED → PASSED / NOT_PASSED (DOCTORAL_BOARD, COORDINATOR, MENTOR). Each member signs for themselves; the third signature moves the submission, by the last signer, through V77's guard. A change of the outcome or its note before then clears the signatures; each signature names the record version it attests and keeps the signer's name, role and seat. `activity_submission_one_pass_uq` states the one-pass rule on its own (V66's `definition_id` already avoids the join). **Provisional:** when outcomes are recorded (the HELD reading), any member records, a no-show is NOT_PASSED with a note, no withdrawal once recorded (`seminars-conferences-tasks.md`) | M | A42.3e | `db/migration/` |
| 🟡 | 15 | **A42.5b** | **Conference session screen (diagram A.2).** Walk the agenda (call the candidate → presentation → discussion → evaluation), record the outcome, members sign; repeat until the agenda is done, then the event can go → HELD **Built:** `/commissions/sessions` for organisers of the programme and commission members, including the school's representative (`DOCTORAL_BOARD`); a member sees the outcome and signatures of their own candidates only. Outcomes are recorded or changed while the event is PUBLISHED and its date has come, and signed until ARCHIVED; → HELD needs every agenda candidate decided, → ARCHIVED every record signed, and the event screen explains a gated step instead of offering it (V78, **provisional**) | M | A42.5a, A42.1d | `web/commission/`, `templates/` |
| 🟡 | 16 | **A42.5c** | **Printable записник** with ОСВОЕНИ / НЕОСВОЕНИ ЕКТС and the 3 signatures, filed to the досие **Built:** `/commissions/minutes/{id}` and the student's `/my/activities/{id}/minutes`, rendered only from the persisted outcome and signatures, marked as a draft until all three sign; print CSS. **Not built:** a link from the staff досие page (A42.6b) | S | A42.5b | `templates/` |
| ✅ | 16 | **A42.5d** | **Retake.** A NOT_PASSED student may submit to a later event of the same definition; the guard allows it and the student screen offers it **Done:** the guard already allowed it (V61/V66); V78 adds the signed outcome that makes NOT_PASSED. `/my/activities` offers "apply again", lists earlier attempts, and refuses a new пријава for a passed obligation | S | A42.5a, A42.2b | `db/migration/`, `web/candidate/` |
| ☐ | 17 | **A42.4a** | **Seminar review comments and signatures.** Per-member comments tied to a **submission version**, per-member signatures on the review; a new upload resets every signature; REVIEWED needs **all 3 signatures on the latest version** | M | A42.3e | `db/migration/` |
| ☐ | 18 | **A42.4b** | **Commission screen (seminar).** Read the latest version, comment, request changes (→ CHANGES_REQUESTED), sign | M | A42.4a | `web/commission/`, `templates/` |
| ☐ | 18 | **A42.4c** | **Student correction loop (diagram A.3).** See each member's comments, upload a corrected version, resubmit (→ UNDER_REVIEW). No terminal "failed" state (#11) | S | A42.4a, A42.2d | `web/candidate/` |
| ☐ | 19 | **A42.4d** | **Coordinator validation REVIEWED → PASSED.** Faculty practice (docx §5.1), not Art. 42; say so in the migration header | S | A42.4a | `db/migration/`, `web/activities/` |
| ☐ | 20 | **A42.4e** | **Printable рецензија / seminar записник** with the 3 signatures and the validation. One document or two is open (#24) | S | A42.4d | `templates/` |
| ☐ | 21 | **A42.6a** | **`doctoral_student_activity_ects` view**: earned ECTS per activity (PASSED only) and the total out of 18. The first piece of RC.17 | S | A42.4d, A42.5a | `db/migration/` |
| ☐ | 22 | **A42.6b** | **Досие display.** On the student file and `/my/activities`: each activity with date, commission, links to the рецензија / записник, ECTS. `ADMIN_OFFICE` sees the same | S | A42.6a | `web/`, `templates/` |
| 🟡 | 23 | **A42.0d** | **Current semester and study year (V71, V76).** Every student has one: an enrolled student starts in I, and staff record each later one, with a reason, in the student file. For the students enrolled before V71, V76 calculated the semester once from the start of teaching, less time on hold or interrupted; staff correct it where needed. The database derives the year and audits changes. Home reminders include earlier unfinished obligations. **Open** — decide who owns re-enrolment and whether to enforce a semester gate on submission (question #13) | M | RC.15 design | `db/migration/`, `model/`, `service/` |
| ✅ | 24 | **A42.7c** | **Admin hamburger menu**: корисници / содржина / поставки, with `/activities/**` under it. Links to the existing coordinator assignments, student records, applications, calls, event management and role switcher | S | A42.1d | `templates/fragments.html` |
| 🟡 | 25 | **A42.7d** | **Docs.** Add slice 8 to "What is built", the "before you change" pitfalls, and an end-to-end click-through in `STEP-BY-STEP.md`. **Done for everything built so far**, with the click-through followed on a fresh database. **Left:** A42.3–A42.6 each add their own steps and pitfalls when they land | S | all above | `docs/` |

#### E-mail notifications (⚠️ to discuss with the team first)

> **Not agreed.** A proposal: a database outbox written in the caller's transaction, a scheduled
> dispatcher, a `Mailer` with logging and SMTP implementations, and recipients always addressed through
> `app_user.email`. **Nothing below starts until the team has settled questions E1–E6** in
> [`notes/seminars-conferences-tasks.md`](notes/seminars-conferences-tasks.md): whether to build it now,
> the single contact address, accounts without e-mail, duplicate accounts, which events send mail, and
> FINKI's SMTP relay. Until then the banner (A42.1e) stands in.

| ☐ | Step | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|---|
| ✅ | 26 | **A42.8a** | **Mail infrastructure.** `spring-boot-starter-mail`, `phd.mail.*` / `spring.mail.*`, `Mailer` with `LoggingMailer` and `SmtpMailer`, Mailpit for dev. *Built with `phd.mail.transport=log` as the default; E6 (FINKI's relay and sender address) is still open and only changes properties, not code* | S | E1, E6 | `pom.xml`, `config/`, `service/` |
| ✅ | 26 | **A42.8b** | **`notification_outbox` migration.** `recipient_user_id` (FK `app_user`), address at send time, template, JSON params, locale, status PENDING / SENT / FAILED / NO_ADDRESS, attempts, `last_error`, timestamps, source link. *V55. Adds `next_attempt_at` for A42.8d's backoff; the source link is `source_type` + `source_id`, not an FK; a guard trigger fixes the content at enqueue and makes SENT rows final. Built on the E2 proposal (`app_user.email` is the one address), which is still to be confirmed* | S | E1, E2 | `db/migration/` |
| ✅ | 27 | **A42.8c** | **`NotificationService.enqueue(...)`.** Outbox row plus in-app notice in the caller's transaction; recipients resolved through `app_user`; duplicates removed by `lower(email)`. *`Propagation.MANDATORY`. The notice needed a table: V56 `in_app_notice`, one per account (the bell), while mail is one per address. Recipients are an account, a candidate or a mentor; no account or an inactive one is written nowhere and returned as `unreachable` (E3 proposal). Blank addresses are never merged, so the dispatcher marks each NO_ADDRESS* | M | A42.8b, E3, E4 | `service/` |
| ✅ | 28 | **A42.8d** | **Dispatcher.** `@EnableScheduling`, batches with `SKIP LOCKED`, retry with backoff, FAILED after N attempts; tests with `LoggingMailer`. *`NotificationDispatcher`, every 30 s, up to 50 mails. One transaction per mail, not per batch, so a crash can repeat one mail and never a batch. 10 attempts, waiting 1 min and doubling (about 8½ h in all); `phd.mail.dispatch.*`. The address is re-read on every attempt. The timer is off in the tests (`src/test/resources/config`)* | M | A42.8a, A42.8b | `service/impl/` |
| ✅ | 29 | **A42.8e** | **Templates and wiring.** `templates/mail/*.html`, subjects in all three bundles; triggers agreed in E5, starting with event OPEN (A42.1e) and submission returned (A42.2e). **Built:** `ThymeleafMailRenderer` (the subject is the template's `<title>`, the plain text is derived from the HTML), `event-open` and `submission-returned` in both languages, `ActivityNotifications` to build them, and `phd.mail.disabled-templates` to switch one off (E5 proposal). **Triggers:** `ActivityEventService.step` on → OPEN mails the programme's enrolled students who have no live submission for the obligation, and their mentors; `ActivitySubmissionService.returnToStudent` mails the student the reason. Both in the transaction of the status change. Until the semester is stored (A42.0d) the first goes to students of every semester. Further mails wait for E5 | M | A42.8c, E5; the triggers: A42.1b, A42.2e | `templates/mail/`, `messages*.properties` |
| ✅ | 30 | **A42.8f** | **Coordinator view** of the outbox per event (sent / failed / no account), flagging mentors without an account. **Built:** `/activities/mentors-without-account` (mentors of current students with no account or a deactivated one, in the coordinator's programmes; worked out from the students, because the outbox has no row for them), `ActivityMailService.deliveries(…)` and the `activities/fragments :: deliveries` list. **Shown** on the event's page once it is past DRAFT: the event's own mails and its submissions', with a link to the mentors without an account | S | A42.8d; the event page: A42.1d | `web/activities/` |

**Out of scope for slice 8:** the индекс signature (#10; additive later, one status after PASSED),
PDF generation (the pages use print CSS), joint seminars with other universities (Art. 42(3)), the
year-1 preparatory activities, and the thesis defence (Art. 43). E-mail is not out of scope any
more, but it waits on the team decision above.

---

## Appendix — coverage against the professor's specification

Checked line by line against `docs/sources/professor-spec.pdf`. This is the "did we meet the spec"
audit, as distinct from "what do I build next" above. Legend: ✅ done · 🟡 partial · ❌ not started.

### Актери

| Actor | Role code | State |
|---|---|---|
| Кандидат | `CANDIDATE` | ✅ registers, applies, uploads, tracks, appeals, enrols |
| Координатор на студиска програма | `COORDINATOR` | ✅ конкурс setup, academic review (V12), contract signature · bound to the assigned programmes for the договор, `/council`, `/review`, `/reports` and `/students` (V36–V37, **TX.9**, **TX.22**) · `/calls` is конкурс-wide and not scoped |
| Ментор | `MENTOR` | ✅ Art. 31 consent; picks and signs subjects |
| Стручен совет за докторски студии | `DOCTORAL_BOARD` | ✅ confirms and publishes final lists (`/board/**`) |
| Систем администратор | `SYSTEM_ADMIN` | ✅ role switching, edit/delete/force status |
| Административна служба | `ADMIN_OFFICE` | ✅ document-completeness review (`/review/**`) |
| Совет на студиска програма | `SP_COUNCIL` | ✅ eligibility, ranking, прелиминарни листи, приговори |

`WebsiteAdministrator` appears in the spec but is **not implemented** and has no `ActorRole`
— publishing to the website is out of scope.

### Управување со конкурс — Art. 20(5) required fields

| Field | State |
|---|---|
| академска година | ✅ |
| назив на конкурс | ✅ |
| назив на студиска програма | ✅ per programme, via `call_study_program` |
| **организатор/единица** | ✅ `call.organizer_unit` (V15) |
| број на слободни места | ✅ per programme |
| листа на ментори | ✅ accreditation screen with places used/free; required before publication |
| **времетраење на студиите** | ✅ `call_study_program.study_duration_years` (V15); null = as the programme states |
| **услови за запишување** | ✅ thresholds configured **and** `admission_conditions` prose (V15) |
| **критериуми за селекција** | ✅ `call.selection_criteria` (V15); required at publication |
| висина на школарина **и другите давачки** | ✅ `tuition_amount` + `other_fees` (V15) |
| услов/доказ за англиски | ✅ (`english_level_min`) |
| рокови (сите пет) | ✅ ordered and enforced · editable while `DRAFT`, frozen from publication (V33, **TX.6**) |
| **други елементи** | ✅ `call.other_elements` (V15) |
| објава и на англиски јазик (Art. 20(1)) | ✅ every text in both languages, the English required at publication (V50 + V52, **TX.19**) |
| рок за одлучување по приговори (Art. 30) | ✅ `appeal_decision_deadline`, ordered between the filing рок and the конечна листа, frozen at publication; overdue приговори flagged in the inbox (V46 + V53, **TX.20**) |

**Lifecycle** `draft → published → active → closed → archived`: ✅ all five valid, the four
forward steps enforced as the only legal ones (V15), and all driveable from the screen ·
`ARCHIVED → CLOSED` and `CLOSED → ACTIVE` can be taken back by `SYSTEM_ADMIN`, audited, with
every step recorded in `call_status_change` (V51, **TX.11** — reading C of #7, assumed) · ❓ whether a superseded *published* конкурс must be
retained as a distinct version is still open (`open-regulatory-questions.md` #3).

### Управување со слободни места и ментори

| Requirement | State |
|---|---|
| број на слободни места | ✅ set when adding a programme to a конкурс |
| **број на места по ментор** | ✅ set on the accreditation screen, with used/free shown |
| **лимити по организациона единица/област** | ❌ not modelled |
| конкурс linked to accredited mentors with free places | ✅ screen + *"утврдена пред објавување"* enforced by V15 trigger |
| prevent admission over mentor capacity | ✅ **enforced by the database** (V3 trigger), tested |

### Поднесување кандидатура

| Requirement | State |
|---|---|
| избор на студиска програма | ✅ from the public конкурс screen, or the form; only open конкурси offered |
| избор/предлог на ментор | ✅ only accredited mentors offered |
| внес на лични и контакт податоци | ✅ at registration |
| внес на податоци за претходно образование | ✅ · no DB guard after submission → **TX.12** |
| внес на просек | ✅ **per cycle** (Art. 21 *посебно*) |
| внес на истражувачки интерес | ✅ |
| прикачување документација | ✅ |
| configurable required-document list per конкурс | ✅ configuration screen per конкурс/programme |

**Automatic checks:** сите задолжителни полиња 🟡 HTML-level only · сите задолжителни
документи ✅ DB-enforced, the message names them · дозволен формат 🟡 DB-enforced but the
error is raw → **TX.2** · почитувани рокови ✅ DB trigger.

**Statuses** — all fourteen exist and are enforced by the guard. ✅

### Валидација на кандидатура

| Requirement | State |
|---|---|
| Администратор/служба: комплетност на документи | ✅ `/review/**` |
| Координатор: соодветност, просек, критериуми, ментор | ✅ eligibility screen, `/council/applications/{id}` |
| исход ELIGIBLE / ELIGIBLE_WITH_EXCEPTION / INELIGIBLE | ✅ computed and recorded |
| структурирана причина за одбивање | ✅ all seven reason codes, FK-enforced |

### Листи · Приговори · Конечна листа · Запишување

| Area | State |
|---|---|
| Preliminary lists, anonymised by шифра | ✅ ranked by the совет, published immutable (V7, V21) |
| Appeals — submit | ✅ candidate files тип, образложение and прилози; рок enforced by V16 |
| Appeals — decide, finality | ✅ council inbox + decide screen; ruled once, irreversibly (Art. 28(3)) |
| Final list by the Стручен совет | ✅ confirm and publish; refused while candidatures are unresolved (V19) |
| Enrollment, contract, three signatures, dossier | ✅ `/enrollment/**`; рок enforced by V17 · an enrollment is reversed only by the explicit, audited undo (V34, **TX.8**) |
| Following one's own application status | ✅ shown on list and detail, with the full status history as a timeline on the detail (**TX.4**) |

### Foundations — done, do not rebuild

| Thing | Where |
|---|---|
| Database V1–V38, every rule enforced, each migration citing its article or elaborate table — except V26, which cites nothing (the closest article is Art. 47(1), and it disagrees: open question #14; its successor V74 cites what there is; V42 models Art. 47(1) itself). V28–V32 are the H.5 fixes | `src/main/resources/db/migration/` |
| Eligibility rules U1–U5 — pure Java, no Spring, no DB | `eligibility/` |
| Subject-selection rules — pure Java, no Spring, no DB | `subjects/` |
| `EligibilityService` — runs the rules, records the result | `service/admission/` |
| `ApplicationTransitionService` — **the only legal way to change status** | `service/common/` |
| Login + seven roles + `CurrentUser` | `config/SecurityConfig` |
| Document upload, local disk | `service/common/DocumentStorage` + `impl/LocalDiskDocumentStorage` |
| Administration — role switch, force status, edit/delete | `service/common/AdminService`, `web/common/admin/` |
| Layout, FINKI theme, MK/EN i18n | `templates/fragments.html`, `static/css/app.css` |
| Demo data — seven accounts, an open конкурс, Ана at `FINAL_ACCEPTED` | `config/DevDataSeeder` |
| CI runs the Java tests and PostgreSQL scripts on every PR. The constraint coverage check has no exceptions left (**H.3b**) | `src/test/` |
