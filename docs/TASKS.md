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
3. **Branch as `feature/TX.4-status-timeline`** and title the PR `TX.4 — …`, so the review
   and the task line up without anyone explaining which is which.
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
| **7 — Annual progress reports** | Enrolled students record yearly progress and conference activity; mentor reviews first, coordinator approves or requests changes | enrolled candidate, `mentor`, `koordinator` | `/my/progress/**`, `/mentor/progress/**`, `/reports/**` | V26 |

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
  Selection rules are enforced twice (`SelectionRules` + V25); rule 1 is a lower bound, so it
  is checked at signing, not on insert. Задолжителни предмети are outside every rule. Four
  courses have no code in the source — **do not invent them**.

---

## Open tasks

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ☐ | **T6.8** | **The Совет's review of cross-programme subject choices.** Rule 4 of the elaborate (p.18) is a review obligation, not a bar to signing; `selection_needing_council_review` (V25) surfaces the cases and nothing acts on them | M | — | `web/admission/council/`, `service/` |

### Cross-cutting

> Not owned by a slice. TX.8, TX.10 and TX.11 each wait on an open regulatory question — read the note before starting.

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ✅ | **TX.1** | **Take the remaining flash messages through i18n.** 8 hardcoded Macedonian `notice` strings survive in 3 controllers — `CandidateApplicationController` (4), `AdminController` (3), `MentorController` (1); `grep -n 'addFlashAttribute("notice", "' -r src/main/java` finds them. `RegistrationController` already does this correctly with `errorKey` — **copy its pattern** | M | — | `web/**`, `messages*.properties` ⚠️ shared |
| ✅ | **TX.2** | **Friendly "disallowed document format" message.** The FK rejects it, but the user sees a raw database error | S | — | `web/admission/candidate/` |
| ✅ | **TX.3** | **Stop surfacing raw `e.getMessage()` to users** — several controllers pass exception text straight to the view. Related to TX.1 and TX.2 | M | TX.1 | `web/**` |
| ☐ | **TX.4** | **Status history timeline** on the candidate's application detail. `application_status_change` already holds every step with actor and timestamp; nothing displays it | S | — | `web/admission/candidate/`, `templates/candidate/` |
| ☐ | **TX.5** | **`@WebMvcTest` coverage for the new screens.** The конкурс, review, council, appeal, mentor and enrollment screens have tests; `CandidateApplicationController`, `BoardController`, `AdminController` and `OpenCallController` have none | M | — | `src/test/java/.../web/` |
| ☐ | **TX.6** | **Let `SYSTEM_ADMIN` edit a конкурс, and let a `DRAFT` конкурс's рокови be edited.** The admin tools edit applications but not конкурси; and a конкурс's five deadlines cannot be changed after creation even while it is still `DRAFT` and nobody has applied | M | — | `web/common/call/`, `web/common/admin/`, `templates/call/` |
| ☐ | **TX.8** | **A студентско досие outlives its enrollment.** `SYSTEM_ADMIN` can move an application out of `ENROLLED` and `doctoral_student` stays — V6 guard 3 checks the status only at INSERT. Leaves a матичен број on an application that is not enrolled. **Read `open-regulatory-questions.md` #5 first: what the досие should do is genuinely unanswered** | M | — | `db/migration/`, `service/*/impl/` |
| ☐ | **TX.9** | **Nothing scopes a `COORDINATOR` to a programme.** Any координатор may affix the Art. 32(2) `HEAD` signature to *any* договор in the system, and the same gap applies to the academic-review screens under `/council/**`. **Not a quick fix: no coordinator↔programme link exists** in the model or the schema, so this is modelling work before it is authorization work | **L** | — | `model/`, `db/migration/`, `service/*/impl/` |
| ☐ | **TX.10** | **`application.status` can drift apart from the records that describe it.** `eligibility_outcome` and `doctoral_student` are both written beside a status change and then never re-checked, so an out-of-band edit desyncs them: an application can be missing from *both* `/council/queue` and `/council/decided`, or appear in both at once. Same family as **TX.8** — read that and `open-regulatory-questions.md` #5 together | M | — | `db/migration/`, `service/*/impl/` |
| ☐ | **TX.11** | **A конкурс's lifecycle cannot be stepped back, at all.** V15 permits four forward steps and carries no `app.admin_override` hatch, so undoing an accidental archive needs `ALTER TABLE ... DISABLE TRIGGER`. Hit for real on 2026-09-03. **Read `open-regulatory-questions.md` #7 first** — whether reversal is allowed, and how far, is unanswered; `call` also has no status history to audit one with | M | — | `db/migration/`, `service/*/impl/`, `web/common/call/` |
| ✅ | **TX.12** | **`prior_education` has no database guard at all.** The DRAFT-only rule for adding, editing and deleting a prior study lives solely in `CandidateApplicationServiceImpl.requireDraft` — the table has only a touch trigger. These rows are what U1 and U2 are computed from (Art. 21), so editing one after submission rewrites the basis of a decision | M | — | `db/migration/`, `service/*/impl/` |
| ✅ | **TX.13** | **Lost updates.** Only `Call` has `@Version`; Hibernate writes every column on UPDATE, so two edits of the same `Application` or `DoctoralAnnualReport` (mentor feedback vs. a student's draft save) silently overwrite each other | M | — | `model/` |
| ✅ | **TX.14** | **Subject-selection race.** `SubjectEnrolmentServiceImpl.addCourse` checks the upper bounds in Java and V25's trigger takes no lock, so two concurrent adds can give one teacher three electives. Capacity (V3) is safe — it locks `FOR UPDATE` | S | — | `db/migration/` |
| ✅ | **TX.15** | **An appeal-admitted candidate has no rank on the конечна листа.** `FinalListServiceImpl.getRankFromEntries` reads only `PRELIMINARY_ADMITTED`, so rank is NULL for anyone admitted on appeal. Needs a reading of Art. 26(2)/29 first: rank must be inherited, never invented | M | — | `service/*/impl/` |
| ✅ | **TX.16** | **`application_code` is `VARCHAR(16)`** while the generated code is `<programme>-YYYY-XXXXXX`: a programme code of 5+ characters makes every submission fail as "transition rejected" | S | — | `db/migration/` |
| ✅ | **TX.17** | **Deleting an annual report with conferences fails** (latent — nothing deletes reports yet). V26's `guard_conference_report_editable` reads the parent's status during the cascade, finds no row, and raises | S | — | `db/migration/` |
| ☐ | **TX.7** | **Make the mentor's consent screen readable.** One flat row per candidate with a stage dropdown, and a second table of recorded consents that does not say *whose* they are | M | — | `web/enrollment/mentor/`, `templates/mentor/` |
| ☐ | **TX.18** | **Art. 20(4)'s five months is hardcoded.** `call_published_5_months_ck` (V1) writes `INTERVAL '5 months'` into the CHECK, while every other legal number (ECTS, GPA, English level) is configured. Either move it to configuration like the rest, or record in `notes/conventions.md` §4 why a universal Правилник number is the exception | S | — | `db/migration/`, `docs/notes/` |
| ☐ | **TX.19** | **The конкурс has no English version.** Art. 20(1): *„Конкурсот треба да биде објавен и на англиски јазик“*. `call` has `name_en`, but `admission_conditions`, `selection_criteria`, `other_elements` and the programme texts are one language only, and `/open-calls` shows them as entered | M | — | `db/migration/`, `web/common/call/`, `templates/call/` |
| ☐ | **TX.20** | **No рок for deciding a приговор.** Art. 30 puts the deadline *„за одлучување по приговори“* in the конкурс; `call` has the filing рок (`appeal_deadline`) but none for the совет's ruling. `final_list_date` bounds it only implicitly. Decide whether a sixth deadline is needed, or whether `final_list_date` is that deadline and say so | S | — | `db/migration/` |
| ☐ | **TX.21** | **The mentor's yearly report (Art. 45) is not modelled**, and V26's report is authored and approved by different actors than any article names. **Read `open-regulatory-questions.md` #14 first** | M | #14 | `db/migration/`, `service/`, `web/progress/` |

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
- **TX.10 — the pattern, now seen three times.** Every one of these is the same shape: a guard
  checks a condition *at the moment of writing* and nothing re-checks it afterwards, so a
  later out-of-band change leaves two records disagreeing.
  - `doctoral_student` survives its application leaving `ENROLLED` (**TX.8**; V6 guard 3 checks
    only at INSERT).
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
- **TX.11 and TX.6 overlap; do them together.** TX.6 wants a `DRAFT` конкурс's рокови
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
| ☐ | **H.3b** | **Shrink `untested-constraints.txt`.** 149 constraints and triggers predate the naming rule and no test names them; most are *exercised* by service tests but not named, so a test could pass on the wrong rejection. Work through it a migration at a time — a `V<n>_…_tests.sql` per migration, naming each constraint in its labels, deleting its lines from the list. The meta-test refuses a stale line, so the list cannot drift | M | — | `src/test/resources/db/` |
| ✅ | **H.4** | **Section the packages.** Layer first, then section: `model/`, `repository/`, `service/`, `web/` each split into `common/`, `admission/`, `enrollment/`, `progress/` (and `activities/` for slice 8). Renames only, no logic. Templates stay where they are. Rewrite `onboarding.md` §2, whose "stay flat" rule this replaces | M | H.3 | `src/main/java/**`, `docs/notes/onboarding.md` |
| ✅ | **H.5** | **The unblocked defects, each test-first:** TX.16, TX.12, TX.14, TX.17, TX.13, TX.15, then TX.1 → TX.2 → TX.3. One PR per task or small groups. TX.15 reads Art. 26(2)/29 first — if they don't settle it, it is an open question, not a guess | L | H.3 | see each TX row |
| ✅ | **H.6** | **Close out.** Repeat the H.2 click-through, refresh this file, version 2.3.0 | S | H.5 | `pom.xml`, `docs/` |

### Slice 8 — Art. 42: докторски семинари и годишни конференции

> **Not started.** Two seminars (semesters III, V; 3 ECTS each) and three annual conferences
> (II, IV, VI; 4 ECTS each), 18 ECTS in all. **Read first:** Art. 42 in `regulations.pdf`, and
> `docs/sources/seminars-conferences.md`, which has the docx and the three `.drawio` diagrams as
> text. Open questions **#9–#13** in `open-regulatory-questions.md` are this slice's, and the new
> glossary terms (`ActivityDefinition`, `ActivityEvent`, `ActivitySubmission`, `Commission`) are
> in the glossary in [`notes/conventions.md`](notes/conventions.md).
>
> **Two rules that shape every task below.** (1) The status machine copies **V2**: edges are rows,
> and the guard reads the same `app.actor_*` settings as `ApplicationTransitionServiceImpl`. Do not
> copy V26's hardcoded trigger. (2) V26's `student_conference_participation` covers *external*
> conferences. It is a different concept, so do **not** extend it.
>
> Branch as `feature/A42.<n>-…`. A42.4 and A42.5 can run in parallel once A42.3 is merged.

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ☐ | **A42.1** | **Definitions and events.** `activity_definition` holds the Art. 42 rows per programme (kind, semester, ECTS, `min_pages`, `notice_days_min`, prerequisite), seeded rather than hardcoded. `activity_event` has the lifecycle DRAFT → OPEN → CLOSED → SCHEDULED → PUBLISHED → HELD → ARCHIVED, and a trigger refuses PUBLISHED later than `notice_days_min` before `held_on` (Art. 42(4), seven days). Includes the coordinator's `/activities/**` and a public `/conferences` agenda | M | — | `db/migration/` (next free V), `web/activities/` |
| ☐ | **A42.2** | **The student's пријава (O9-ПДС / O11-ГК).** `activity_submission` with a V2-style status lookup, `activity_allowed_transition` keyed on kind (with `windowed`, `requires_reason` and `member_only`), an audit table, and a guard trigger. The guard checks the page minimum (Art. 42(2): над 5 / над 10) and the prerequisite chain (КОНФ-2 needs СЕМ-1, КОНФ-3 needs СЕМ-2). Uploads go through `DocumentStorage`. The coordinator can return a submission or accept it, and gets a printable O12 list (diagram A.1) | M | A42.1 | `db/migration/` (next free V), `web/activities/`, `/my/activities` |
| ☐ | **A42.3** | **Commissions.** `commission` (one per submission) and `commission_member` (FK `app_user`). A trigger requires exactly 3 members. For a conference the composition is strict per Art. 42(4): a `DOCTORAL_BOARD` member, a `COORDINATOR` and the student's mentor. Proposal is by the mentor or the совет, and approval by the совет (open question #9, both readings encoded). `member_only` edges are checked against membership | M | A42.2 | `db/migration/` (next free V), `config/DevDataSeeder` |
| ☐ | **A42.4** | **Seminar review loop** (diagram A.3). Per-member comments, then the student corrects and resubmits. REVIEWED needs all 3 signatures on the latest version, and signatures reset on a new upload. REVIEWED → PASSED is the coordinator's validation, a faculty practice rather than Art. 42 (docx §5.1) | M | A42.3 | `db/migration/` (next free V), `/commission/**` |
| ☐ | **A42.5** | **Holding a conference and the записник** (diagram A.2). Per candidate, in agenda order, the outcome is PASSED or NOT_PASSED, and needs all 3 signatures. Includes a printable записник. The view `doctoral_student_activity_ects` puts the earned ECTS into the досие | M | A42.3 | `db/migration/` (next free V), `/commission/**` |

**Out of scope for slice 8:** the индекс signature (#10), e-mail (no mail stack exists yet; the
A.1 announcement is a banner instead), PDF generation (the pages use print CSS), the student's
semester (#13), and the joint seminars with other universities in Art. 42(3).

---

## Appendix — coverage against the professor's specification

Checked line by line against `docs/sources/professor-spec.pdf`. This is the "did we meet the spec"
audit, as distinct from "what do I build next" above. Legend: ✅ done · 🟡 partial · ❌ not started.

### Актери

| Actor | Role code | State |
|---|---|---|
| Кандидат | `CANDIDATE` | ✅ registers, applies, uploads, tracks, appeals, enrols |
| Координатор на студиска програма | `COORDINATOR` | ✅ конкурс setup, academic review (V12), contract signature · not scoped to a programme → **TX.9** |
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
| рокови (сите пет) | ✅ ordered and enforced · not editable even while DRAFT → **TX.6** |
| **други елементи** | ✅ `call.other_elements` (V15) |
| објава и на англиски јазик (Art. 20(1)) | 🟡 `name_en` only → **TX.19** |
| рок за одлучување по приговори (Art. 30) | 🟡 implicit in `final_list_date` → **TX.20** |

**Lifecycle** `draft → published → active → closed → archived`: ✅ all five valid, the four
forward steps enforced as the only legal ones (V15), and all driveable from the screen ·
cannot be stepped back → **TX.11** · ❓ whether a superseded *published* конкурс must be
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
| Enrollment, contract, three signatures, dossier | ✅ `/enrollment/**`; рок enforced by V17 · досие outlives a reversed enrollment → **TX.8** |
| Following one's own application status | ✅ shown on list and detail; a history timeline would be better → **TX.4** |

### Foundations — done, do not rebuild

| Thing | Where |
|---|---|
| Database V1–V32, every rule enforced, each migration citing its article or elaborate table — except V26, which cites nothing (the closest article is Art. 45, and it disagrees: open question #14). V28–V32 are the H.5 fixes | `src/main/resources/db/migration/` |
| Eligibility rules U1–U5 — pure Java, no Spring, no DB | `eligibility/` |
| Subject-selection rules — pure Java, no Spring, no DB | `subjects/` |
| `EligibilityService` — runs the rules, records the result | `service/admission/` |
| `ApplicationTransitionService` — **the only legal way to change status** | `service/common/` |
| Login + seven roles + `CurrentUser` | `config/SecurityConfig` |
| Document upload, local disk | `service/common/DocumentStorage` + `impl/LocalDiskDocumentStorage` |
| Administration — role switch, force status, edit/delete | `service/common/AdminService`, `web/common/admin/` |
| Layout, FINKI theme, MK/EN i18n | `templates/fragments.html`, `static/css/app.css` |
| Demo data — seven accounts, an open конкурс, Ана at `FINAL_ACCEPTED` | `config/DevDataSeeder` |
| 37 test classes and 10 SQL scripts, 341 tests, run by CI on every PR. 147 constraints still await a test that names them (**H.3b**) | `src/test/` |
