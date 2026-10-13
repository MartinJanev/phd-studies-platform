# TASKS — what is left to build

**This is the single source of project state.** What is done, what is not, and what to do
next all live here. No other file tracks status: `CLAUDE.md` holds the conventions and
decisions, `STEP-BY-STEP.md` holds the commands and the build pattern, and this file holds
what is left to do.

**Last verified against the code: 2026-08-12.** Verified means each ❌/🟡 below was checked
by reading `src/`, not copied forward from an older note.

---

## How to use this file

1. **Pick a task**, ideally one with no blocker. Slice 2 is the smallest way in.
2. **Claim it in the group chat** and put your name in the Owner column in a small PR.
   Two people silently starting `T3.5` is the failure this column exists to prevent.
3. **Branch as `feature/T3.5-eligibility-screen`** and title the PR `T3.5 — …`, so the
   review and the task line up without anyone explaining which is which.
4. **Tick the box in the same PR** that does the work. A task ticked in a later "docs" PR
   is a task that was ticked from memory.
5. **Read [`STEP-BY-STEP.md`](STEP-BY-STEP.md) §10 first** — it has the real code for
   entity → repository → service → controller → template, and the file to copy each from.
   Don't retype the pattern from memory.

**Before you build anything here, check it doesn't already exist.** This file will drift
like every other; `ls src/main/java/mk/ukim/finki/phd/model/` and a grep cost you thirty
seconds and are always right. If you find a line here that is already done, tick it — that
is a real contribution, not an errand.

**Sizes** are relative, assuming you have done the setup in `STEP-BY-STEP.md` §1–§7:
**S** ≈ an evening · **M** ≈ a weekend · **L** ≈ the biggest single thing on the board.

---

## The board at a glance

One application moves left to right. **The handoff between slices is always a status** —
that is the only coupling, which is why the slices can be built in parallel.

```
  SLICE 1          SLICE 2            SLICE 3              SLICE 4          SLICE 5
 Кандидат      Админ. служба    Совет / Координатор    Совет + Стручен   Ментор + кандидат
    │                │                   │                    │                 │
  DRAFT              │                   │                    │                 │
    │ submit ────────┤                   │                    │                 │
 SUBMITTED           │                   │                    │                 │
    │                ▼                   │                    │                 │
    │      UNDER_ADMINISTRATIVE_REVIEW    │                    │                 │
    │                │                   │                    │                 │
    │      docs complete?                 │                    │                 │
    │        ├── no ──> INELIGIBLE (reason: INCOMPLETE_DOCUMENTS)                │
    │        └── yes ──┤                  │                    │                 │
    │                  └──> UNDER_ACADEMIC_REVIEW              │                 │
    │                                     │                    │                 │
    │                            U1–U5 evaluated               │                 │
    │                     ├── ELIGIBLE / ELIGIBLE_WITH_EXCEPTION                 │
    │                     └── INELIGIBLE (structured reason)   │                 │
    │                                     │                    │                 │
    │                                  RANKED                  │                 │
    │                                     │ publish prelim. lists (anonymised)   │
    │                     PRELIMINARY_ACCEPTED / PRELIMINARY_REJECTED            │
    │                                     │                    │                 │
    │  file appeal ──────────────────────────────────> APPEAL_SUBMITTED          │
    │  (T1.1 screen,                      │                    │                 │
    │   T4.1 entity)                      │            council decides — FINAL   │
    │                                     │                    │                 │
    │                                     │       FINAL_ACCEPTED / FINAL_REJECTED│
    │                                     │                    │                 │
    │                                     │                    └──> mentor final │
    │                                     │                         consent      │
    │                                     │                              │       │
    └─────────────────────────────────────────────────────────────> ENROLLED ◄───┘
                                                             (contract + 3 signatures)
```

Running alongside all of it, with no status of its own: **Slice 0**, the coordinator's
setup — create конкурс, add programmes, set slots, set required documents, accredit
mentors. *Everything above depends on it, and it is now built.*

| Slice | Owner | Tasks | Done | State |
|---|---|---|---|---|
| **0 — Coordinator setup** | *done* | 5 | 5 | ✅ a конкурс can be built and driven from the UI |
| **1 — Candidate portal** | *done* | 1 | 1 | ✅ complete — the appeal screen |
| **2 — Administrative review** | *done* | 4 | 4 | ✅ queue, detail, both transitions, all tested |
| **3 — Academic review & ranking** | *done* | 9 | 9 | ✅ eligibility, ranking and both прелиминарни листи |
| **4 — Appeals & final list** | *done* | 9 | 9 | ✅ приговори + final-list confirmation/publication are implemented end to end |
| **5 — Enrollment & contract** | *done* | 10 | 10 | ✅ contract, signatures, enrollment and dossier flow |
| **X — Cross-cutting** | *unclaimed* | 12 | 0 | 🟡 polish |

**Suggested order:** Slice 2 → 3 → 4, with 5 running in parallel (its Half B only needs
`FINAL_ACCEPTED`, which you can force as `admin` while developing). Slice 0 is done, so every
other slice can now be demoed against a конкурс built through the UI rather than seeded data.

**Blocked? Don't wait.** Log in as `admin` and force the status you need, or edit the row:
`docker exec -it phd-db psql -U phd -d phd`. Nobody should sit idle waiting for a slice.

---

## Slice 0 — The coordinator's setup · ✅ done

> **A конкурс can now be built end to end from the UI, with no seeded data.** Create it as
> a DRAFT, state its Art. 20(5) elements, add programmes, configure the required documents
> and the accredited-mentor list, publish, and drive it to `ARCHIVED`.
>
> **Receives:** nothing. **Hands on:** a properly configured конкурс to Slice 1.
> **Actor:** `COORDINATOR` (and `SP_COUNCIL` — the spec is ambiguous, both are permitted).
> **Login:** `koordinator` / `lozinka`. **Route `/calls/**` is wired** to both roles.
>
> **Screens:** `templates/call/{list,detail,programme,mentors}.html`, all under `/calls`.
> `detail` holds the конкурс-level fields and the one-step lifecycle button; `programme`
> holds the Art. 25 required-document list and the per-programme prose; `mentors` holds
> accreditation with places used/free.
>
> **What the database now refuses** (V15, on top of V1's five-month and deadline rules):
> publishing a конкурс with no programmes, with a programme that has no accredited mentor
> (Art. 20(3)), or with no критериуми за селекција (Art. 20(5)); and any lifecycle step
> that is not one of the four forward moves.
>
> **The candidate's side of it (Art. 20(1)).** `/open-calls` is a **public** screen — no
> login — listing every конкурс that is PUBLISHED or ACTIVE and still inside its рок за
> пријавување, with its deadlines, places, tuition, duration and conditions, and a
> *Пријави се* link per programme that carries the choice into the application form. A
> конкурс nobody can read is not published.
>
> **It also fixed a real defect.** The candidate's programme dropdown was
> `findAllForDisplay()` — *every* programme ever configured, including ones on DRAFT,
> CLOSED and ARCHIVED конкурси. A candidate could fill in an entire application against a
> draft конкурс and only be refused at submission, by the trigger. Everything offered to a
> candidate now goes through `CallService.openProgrammes()`.
>
> **Read `CallServiceImpl` before extending this** — configuration is DRAFT-only, and the
> reason is open question #3, not squeamishness.

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ☑ | **T0.1** | **Required-document config screen** per конкурс/programme. Coordinator picks from the eight fixed `document_type` rows and marks each mandatory or not | M | — | `service/CallService` + impl, `web/call/`, `templates/call/` |
| ☑ | **T0.2** | **Drive the конкурс lifecycle** `ACTIVE → CLOSED → ARCHIVED`. Only `DRAFT → PUBLISHED` has a screen today (`CallController` line 87) | S | — | `service/CallService` + impl, `web/call/`, `templates/call/detail.html` |
| ☑ | **T0.3** | **Mentor accreditation screen** — add/remove accredited mentors on a конкурс, set slots each, show how many are used. The table (`call_study_program_mentor`) and the V3 capacity trigger exist; **nothing in the UI writes them** | M | — | extend `service/MentorService` + impl, `web/call/`, `templates/call/` |
| ☑ | **T0.4** | **V15 migration — the Art. 20(5) fields we never modelled:** организатор/единица, критериуми за селекција, други елементи. Also restate времетраење на студиите per конкурс (it lives only on `study_program`) | S | — | `db/migration/V15__*.sql`, `model/Call.java`, `web/call/` |
| ☑ | **T0.5** | Enforce *"листата на ментори утврдена **пред** објавување"* — refuse `publish()` when a programme on the конкурс has no accredited mentors | S | T0.3 | `service/impl/CallServiceImpl`, ideally also a DB guard |

**⚠️ Notes**
- **T0.1:** creating *new* document types is deliberately **not** allowed. The coordinator
  picks from the eight fixed types; `OTHER` is the escape hatch for *"други документи
  утврдени во конкурсот"*.
- **Migration numbering: V16 is applied. The next free number is V17.** There is no V13 —
  it was skipped while numbering and never existed. **Never edit an applied migration** —
  Flyway checksums them, and V16 is now in everyone's database.
- **T0.4 covers two Art. 20(5) elements the audit had ticked as done.** Reading the
  Правилник rather than the notes turned up *"износот на школарината **и другите
  давачки**"* (plural — only tuition was modelled) and *"условите за запишување"* as prose
  the Конкурс must carry, distinct from the U1–U3 threshold columns. Both are now columns
  on `call_study_program`, along with U5's `additional_conditions`, which the T3.5
  eligibility screen will need to display.
- **`study_duration_years` is nullable on purpose.** Null means the конкурс states no
  duration of its own and the study programme's stands. Read it through
  `CallStudyProgram.effectiveDurationYears()`, never raw.
- **Two assumptions were encoded, both cheap to reverse.** The lifecycle is exactly the
  four forward steps, so a DRAFT конкурс cannot be abandoned without publishing it —
  nothing in Art. 20 describes abandonment either way. And configuration is DRAFT-only,
  because amending a published конкурс is the "верзионирање" open question (#3), not an
  edit. Both are in the V15 header.
- **Still not modelled:** *"лимити по организациона единица/област"* from the spec's
  "Управување со слободни места и ментори", and there is no screen for editing a
  programme's numeric configuration (slots, thresholds) after it is added — only its prose.

---

## Slice 1 — Candidate portal · ✅ done

> **This is the worked example.** Everything a кандидат does alone: make an account, fill in
> an application, attach paperwork, submit. The only slice a member of the public touches.
>
> **Receives:** a published конкурс. **Hands on:** `SUBMITTED` → Slice 2.
> **Login:** `ana` / `lozinka`.
>
> **Built:** self-registration, list my applications, create a draft, add prior education
> (просек per cycle, Art. 21 *посебно*), propose an accredited mentor, upload documents
> against the конкурс's required-document checklist, delete a draft, and submit — where the
> submit is refused **by the database** if a required document is missing. And, once a
> preliminary outcome is against them, **file a приговор** (Art. 28) with тип, образложение
> and прилози, then watch for the council's ruling.
>
> **Entities:** none left. `Candidate`, `Application`, `PriorEducation`,
> `ApplicationDocument`, `DocumentType`, `CallStudyProgramRequiredDocument`, `Appeal` and
> `AppealDocument` all exist.
>
> **Read before building any other slice:** `web/candidate/CandidateApplicationController`,
> `service/impl/CandidateApplicationServiceImpl`, `templates/candidate/application-detail.html`.

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ☑ | **T1.1** | **Appeal-filing screen.** A candidate whose outcome was `PRELIMINARY_REJECTED` or `INELIGIBLE` writes an образложение, attaches evidence, and files. Performs T11/T12 | M | **T4.1** (shares the `Appeal` entity) | `service/AppealService`, `web/candidate/CandidateAppealController`, `templates/candidate/appeal.html` |

**⚠️ Notes**
- **T1.1 shared the `Appeal` entity with Slice 4**, so it was built together with T4.1 and
  T4.2 in one PR. `AppealService` holds the candidate half only; the council's `decide(...)`
  is T4.3 and adds one method.
- **The appeal window is a deadline on the `Call` — and until V16 nothing enforced it.**
  This file used to claim the database rejected a late filing; it did not. `appeal_window_tg`
  (V16) now does, which is what the spec's *"во рок утврден со конкурсот"* requires.
- **`/my/**` already covers the screen** in `SecurityConfig`, so T1.1 touched no shared
  config. `/appeals/**` for the council is still T4.8.
- **A no-op transition is not an illegal one.** V2's guard returns early when the new status
  equals the old, so re-filing an appeal slipped through as a silent no-op until
  `AppealService` refused it explicitly. Worth knowing in any slice that assumes the guard
  rejects re-entry into the current status.

---

## Slice 2 — Administrative review · ✅ done

> **The paperwork gate.** Someone in the служба opens a submitted application and answers
> one question: *is the documentation complete?* If yes it goes to the academics; if no it
> is rejected with a structured reason. **No academic judgement happens here** — this slice
> never looks at grades.
>
> **Receives:** `SUBMITTED` (Slice 1). **Hands on:** `UNDER_ACADEMIC_REVIEW` → Slice 3, or
> terminates at `INELIGIBLE` with reason `INCOMPLETE_DOCUMENTS`.
> **Actor:** `ADMIN_OFFICE`. **Login:** `sluzba` / `lozinka`.
> **Route `/review/**` is already wired** to `ADMIN_OFFICE`, `COORDINATOR`, `SP_COUNCIL`.
>
> **Entities to write: none.** Slice 1's upload feature already built
> `ApplicationDocument`, `DocumentType` and `CallStudyProgramRequiredDocument`, *and* the
> required-vs-attached comparison already exists as
> `CandidateApplicationService.requiredDocuments(...)` returning
> `RequiredDocumentStatus(documentTypeCode, mandatory, attached)`. **Reuse it — do not
> write it again.**
>
> **The database already guarantees:** only your three moves are legal for `ADMIN_OFFICE`; a
> move to `INELIGIBLE` without a reason code is refused; both steps are audited with your
> username.
>
> **Slice done when:** you can take a submitted application to academic review *or* reject
> it with a reason, and `application_status_change` shows both steps with your username.

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ☑ | **T2.1** | `AdministrativeReviewService` + impl — two methods, each a thin call to `ApplicationTransitionService`. Almost no logic of your own | S | — | `service/`, `service/impl/` |
| ☑ | **T2.2** | **Queue screen** — applications with status `SUBMITTED`: шифра, programme, submission date, newest first, each linking to the detail | S | T2.1 | `web/review/`, `templates/review/queue.html` |
| ☑ | **T2.3** | **Detail screen** — candidate data, prior education, and the document list with each required item marked present/missing. Two actions: *Премини на академска проверка* and *Одбиј — некомплетна документација* (**must** collect a reason) | M | T2.1 | `web/review/`, `templates/review/detail.html` |
| ☑ | **T2.4** | **Tests** — both transitions **and their rejection paths**: wrong role refused, `INELIGIBLE` without a reason refused, illegal from→to refused | S | T2.1 | `src/test/java/.../service/` |

**⚠️ The three transitions you own**

```java
transitions.transition(id, ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW, role, user);
transitions.transition(id, ApplicationStatus.UNDER_ACADEMIC_REVIEW,       role, user);
transitions.transition(id, ApplicationStatus.INELIGIBLE, role, user,
                       RejectionReason.INCOMPLETE_DOCUMENTS, "недостасува CV"); // reason REQUIRED
```

Take `role` from `currentUser.role().orElseThrow()` — **never** hardcode `ActorRole.ADMIN_OFFICE`.

---

## Slice 3 — Academic review, eligibility and ranking · ★ the largest

> **Where the Правилник actually decides someone's future.** For each candidate: are
> conditions U1–U5 met? Then rank everyone who qualifies, and publish two anonymised lists.
> This is the intellectual core of the system.
>
> **Receives:** `UNDER_ACADEMIC_REVIEW` (Slice 2). **Hands on:** published preliminary lists
> and `PRELIMINARY_ACCEPTED` / `PRELIMINARY_REJECTED` → Slice 4.
> **Actor:** `SP_COUNCIL` — and `COORDINATOR`, since V12 permits both. **Login:** `sovet`.
> **Route `/council/**` is already wired** to `COORDINATOR` and `SP_COUNCIL`.
>
> **The database already guarantees:** you cannot mark someone `ELIGIBLE` while a condition
> is unmet or still pending; `ELIGIBLE_WITH_EXCEPTION` is possible **only on U2** and only
> where that programme grants the Art. 21 7.50 exception; **a published list and its rows
> are immutable** (Art. 29(3), by trigger, with an audited admin override); you cannot
> accept beyond programme places or mentor capacity.
>
> **Slice done when:** a submitted application can be evaluated, ranked, and appear on a
> published preliminary list identified **only by its шифра**.

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ☑ | **T3.1** | **`AdmissionList` entity** → `admission_list` (V7). Fields: `callStudyProgram`, `listType`, `published`, `publishedAt`, `publishedBy`, `createdAt` | S | — | `model/AdmissionList.java` |
| ☑ | **T3.2** | **`AdmissionListEntry` entity** → `admission_list_entry` (V7). Fields: `admissionList`, `application`, `rank`, `note` | S | T3.1 | `model/AdmissionListEntry.java` |
| ☑ | **T3.3** | Repositories for both | S | T3.2 | `repository/` |
| ☑ | **T3.4** | **Review queue screen** — applications in `UNDER_ACADEMIC_REVIEW` | S | — | `web/council/`, `templates/council/` |
| ☑ | **T3.5** | **Eligibility screen** — *the heart of it.* Show the computed facts (total ECTS **summed**, the **worst** per-cycle просек, English proven or not) with U1–U3 already decided. Then two radio groups for the human decisions: **U4** соодветност на претходните студии, **U5** additional conditions. On save the overall outcome appears | **L** | T3.4 | `web/council/`, `templates/council/` |
| ☑ | **T3.6** | `RankingService` + **ranking screen** — eligible candidates for one programme, a rank number per row | M | T3.5 | `service/`, `web/council/` |
| ☑ | **T3.7** | `AdmissionListService` — build / preview / publish | M | T3.3, T3.6 | `service/`, `service/impl/` |
| ☑ | **T3.8** | **Preliminary lists screen** — build both lists, preview, then publish. **Publishing is one-way; warn before the button.** Lists show шифра, **never a name** | M | T3.7 | `web/council/`, `templates/council/` |
| ☑ | **T3.9** | **Tests** — every U1–U5 outcome path, every transition **including the rejection paths**, and the immutability of a published list | M | T3.8 | `src/test/java/` |

**⚠️ Notes**
- **Slice 3 is complete.** `/council/queue` and `/council/applications/{id}` are the academic
  gate; `/council/programmes` and `/council/programmes/{id}` rank the eligible and form both
  прелиминарни листи. T3.1–T3.3 arrived with Slice 4.
- **Ranking is not computed, and must not be.** Art. 27(1) forms the листа «врз основа на
  условите и критериумите, утврдени со овој Правилник и со Конкурсот», and those criteria are
  free text per конкурс (`call.selection_criteria`) — one may weigh a research proposal,
  another an interview. The screen shows what Art. 21 computed and takes the order from the
  совет. A ranking must be a complete 1..n: a gap or a tie is refused rather than guessed,
  because guessing decides which candidate the совет meant to leave out.
- **Art. 26(2)'s посебна листа holds two different kinds of candidate**: those who failed the
  условите (INELIGIBLE, unchanged) and those who met them but ranked below the places
  (PRELIMINARY_REJECTED). The article says «условите **и** критериумите», which is why.
- **V21 does for the прелиминарни листи what V19 does for the конечна**: refuses to form them
  while any candidature is still at a gate. Its blocking set is smaller — ELIGIBLE and RANKED
  are what this list consumes.
- **The screen offers `PENDING`, and that is the point.** A condition nobody has answered is
  not a rejection: saving with U4 pending records the work and leaves the application at the
  gate. Only a conclusive evaluation transitions it. `AcademicReviewServiceTest` covers all
  three landings.
- **`ELIGIBLE_WITH_EXCEPTION` and `ELIGIBLE` are the same status**, deliberately — the Art. 21
  7.50 route qualifies *how* someone is eligible and lives on the U2 condition row, not on
  `application.status`.
- **When you build T3.6/T3.7, Slice 4 is already waiting for you.** `FinalListServiceImpl`
  inherits its `rank` from a `PRELIMINARY_ADMITTED` list and leaves it NULL while none exists.
  The moment T3.7 writes that list, final-list ranks start being real. Nothing there needs
  changing.
- **Do not re-implement the rules.** `EligibilityService` already runs U1–U5:
  ```java
  var evaluation = eligibilityService.evaluateAndRecord(
          applicationId, EnglishProofStatus.PROVEN, HumanDecision.APPROVED,
          HumanDecision.APPROVED, currentUser.requireUsername());
  ```
- **T3.1 has a CHECK that will bite you:** `published = true` **requires** both `publishedAt`
  and `publishedBy`. Set all three together or the insert fails.
- **T3.5** is the only place the U1–U5 model becomes user-visible, and the only screen where
  a human decision (U4) is recorded. Give this to whoever has the most time.
- **Transitions you own:** `→ ELIGIBLE`, `→ INELIGIBLE` (needs a reason), `→ RANKED`,
  `→ PRELIMINARY_ACCEPTED`, `→ PRELIMINARY_REJECTED`.

---

## Slice 4 — Appeals and the final list

> **Due process.** A rejected candidate contests the decision, the совет rules on it **once
> and irreversibly**, and then the Стручен совет confirms the final list for the whole
> University. Every action here is a legal act under Art. 28–29.
>
> **Receives:** `PRELIMINARY_*` outcomes (Slice 3). **Hands on:** `FINAL_ACCEPTED` → Slice 5.
> **Actors:** `SP_COUNCIL` and `DOCTORAL_BOARD`. **Logins:** `sovet`, `strucen`.
> **Route `/board/**` is already wired** to `DOCTORAL_BOARD`. **`/appeals/**` is not** — see T4.8.
>
> **The database already guarantees:** an appeal may only be filed against a
> `PRELIMINARY_REJECTED` or `INELIGIBLE` outcome (CHECK constraint); a recorded decision
> **cannot be changed or cleared**; only `DOCTORAL_BOARD` may author a `FINAL_*` status;
> published lists show only the шифра.
>
> **Slice done when:** a rejected candidate can appeal, the council can decide once and only
> once, and the Board can publish an anonymised final list.

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ☑ | **T4.1** | **`Appeal` entity** → `appeal` (V8). Fields: `application`, `appealTypeCode`, `preliminaryStatus`, `rationale` (**required**), `submittedAt`, `decision`, `decisionRationale`, `decidedBy`, `decidedAt`. **Coordinate with T1.1** | S | — | `model/Appeal.java` |
| ☑ | **T4.2** | **`AppealDocument` entity** → `appeal_document` (V8). Fields: `appeal`, `fileName`, `contentType` (FK to `allowed_document_format`), `storageRef`, `uploadedAt` | S | T4.1 | `model/AppealDocument.java` |
| ☑ | **T4.3** | `AppealService` — decide an appeal, once and only once | M | T4.1 | `service/`, `service/impl/` |
| ☑ | **T4.4** | **Appeal inbox** (council) — appeals awaiting a decision, with rationale and attached evidence | S | T4.3 | `web/appeals/`, `templates/appeals/` |
| ☑ | **T4.5** | **Decide screen** — accept / reject, with a written rationale. **Warn before saving: this cannot be undone** (Art. 28(3)) | M | T4.3 | `web/appeals/`, `templates/appeals/` |
| ☑ | **T4.6** | `FinalListService` — confirm + publish. Reuses `AdmissionList` with `listType = 'FINAL'` | M | T3.7, T4.3 | `service/`, `service/impl/` |
| ☑ | **T4.7** | **Board screen** — preliminary lists per programme, *Утврди конечна листа*, publish | M | T4.6 | `web/board/`, `templates/board/` |
| ☑ | **T4.8** | Add `/appeals/**` to `SecurityConfig` for `SP_COUNCIL` | S | — | `config/SecurityConfig.java` ⚠️ shared |
| ☑ | **T4.9** | **Tests** — decide-once enforcement, the CHECK on `preliminaryStatus`, only the Board authoring `FINAL_*` | M | T4.7 | `src/test/java/` |

**⚠️ Notes**
- **Slice 4 is complete.** Appeals are handled in `AppealService`; screens are `/appeals`,
  `/appeals/{id}`, `/board/programmes`, and `/board/programmes/{id}`.
- **Allowed outcomes are intentional:** council decides `PRELIMINARY_ACCEPTED` or
  `PRELIMINARY_REJECTED` only (`PARTIALLY_ACCEPTED` is not produced by the app).
- **Hard guards to preserve:** one appeal per application (`appeal_application_uq`);
  `preliminaryStatus` limited to `PRELIMINARY_REJECTED|INELIGIBLE`; if `decision` is set,
  `decidedBy` and `decidedAt` must be set too; only `DOCTORAL_BOARD` can author `FINAL_*`.
- **Accepting an appeal may still fail by design** if mentor consent/capacity or programme
  slots are missing; the ruling rolls back and the appeal remains open.
- **Open regulatory point remains:** which Art. 27(2) list is appealable
  (`docs/notes/open-regulatory-questions.md` #2). Do not widen behavior without a migration.
- **The конечна листа will not be confirmed while candidatures are unresolved.** Art. 28(1) →
  29(2), and V1's `call_deadline_order_ck` already required `appeal_deadline <
  final_list_date`. `SUBMITTED`, `UNDER_ADMINISTRATIVE_REVIEW`, `UNDER_ACADEMIC_REVIEW`,
  `ELIGIBLE`, `RANKED` and `APPEAL_SUBMITTED` all block it; `DRAFT` does not, since an
  unsubmitted application is not a candidature. **V19 is the authority**; the service check
  and the board screen's warning only make it legible. Without this, anyone in those statuses
  was dropped from the list silently — and permanently, because confirmation refuses to run
  twice.
- **`rank` on the final list is INHERITED from the прелиминарна листа, never invented.** Until
  Slice 3 builds that list there is nothing to inherit and `rank` stays NULL, which V7 permits
  (`ale_rank_ck`). Numbering by `applicationCode` would publish arrival order looking like
  merit. **When T3.6/T3.7 land, the inheritance path is already there** — it just starts
  finding entries.

---

## Slice 5 — Mentors, enrollment and the study contract

> **Two halves that share an actor.** **Half A:** who may supervise, and how many students
> each can take. **Half B:** turning an accepted candidate into an enrolled doctoral student
> with a signed contract and a dossier — the last step in the whole system.
>
> **Receives:** nothing for Half A; `FINAL_ACCEPTED` for Half B.
> **Hands on:** `ENROLLED` and a row in `doctoral_student_full`. End of the line.
> **Routes `/mentor/**` and `/enrollment/**` are wired.** Enrollment permits the candidate,
> coordinator, administrative office and system admin; the service maps each signer to the
> one allowed contract role.
>
> **Half A is partly built.** `Mentor`, `CallStudyProgramMentor`, `MentorConsent` and
> `MentorService` (`candidatesFor`, `consentsFor`, `recordConsent`) all exist, and
> `web/mentor/` + `templates/mentor/candidates.html` let a mentor see their proposed
> candidates and grant Art. 31 consent. **The coordinator's accreditation screen is
> [T0.3](#slice-0--the-coordinators-setup)** — it is filed under Slice 0 because it blocks
> everyone, not just this slice.
>
> **The database already guarantees:** acceptance is blocked past mentor capacity *or*
> programme places; a contract can only be generated for a `FINAL_ACCEPTED` application
> (Art. 32); **enrollment requires all three signatures** — the trigger counts them and
> refuses at fewer than 3 (Art. 32(2)); a dossier only opens for an `ENROLLED` application;
> matriculation numbers are unique.
>
> **Slice done when:** an accepted candidate can enrol, and `doctoral_student_full` shows
> them linked to programme, mentor and конкурс.

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ☑ | **T5.1** | **`StudyContract` entity** → `study_contract` (V6). Fields: `application`, `contractNumber`, `generatedAt`, `note` | S | — | `model/StudyContract.java` |
| ☑ | **T5.2** | **`StudyContractSignature` entity** → `study_contract_signature` (V6). Fields: `studyContract`, `signatoryRole` (**студент / раководител / декан**), `signedBy`, `signedAt`. **Composite key** on contract + role | M | T5.1 | `model/StudyContractSignature.java` |
| ☑ | **T5.3** | **`DoctoralStudent` entity** → `doctoral_student` (V6). Fields: `application`, `matriculationNumber` (матичен број, unique), `academicStatus`, `enrolledAt` | S | — | `model/DoctoralStudent.java` |
| ☑ | **T5.4** | Repositories for all three | S | T5.3 | `repository/` |
| ☑ | **T5.5** | `EnrollmentService` — confirm, generate contract, collect signatures, open dossier | **L** | T5.4 | `service/`, `service/impl/` |
| ☑ | **T5.6** | **Enrollment confirmation screen** — candidate with `FINAL_ACCEPTED` confirms. Performs T17 | M | T5.5 | `web/enrollment/`, `templates/enrollment/` |
| ☑ | **T5.7** | **Contract generation screen** | M | T5.5 | `web/enrollment/`, `templates/enrollment/` |
| ☑ | **T5.8** | **Signature collection** — the three signatures. The DB refuses enrollment at fewer than 3 | M | T5.7 | `web/enrollment/`, `templates/enrollment/` |
| ☑ | **T5.9** | Add `/enrollment/**` to `SecurityConfig` | S | — | `config/SecurityConfig.java` ⚠️ shared |
| ☑ | **T5.10** | **Tests** — the three-signature trigger, contract only for `FINAL_ACCEPTED`, matriculation uniqueness, dossier only when `ENROLLED` | M | T5.8 | `src/test/java/` |

**⚠️ Notes**
- **Transition you own:** `FINAL_ACCEPTED → ENROLLED`, role `CANDIDATE` (one of the two
  cases where hardcoding the role is legitimate).
- **раководител vs координатор is an open question** (`open-regulatory-questions.md` #4):
  Art. 32(2) has the раководител sign the договор, the spec names the координатор. T5.2
  stores a `signatoryRole` string, which sidesteps it — **don't resolve it in code**.
- **Splittable between two people** along the A/B line if T0.3 comes back to this slice.

---

## Slice 6 — Наставен кадар, предмети и потпис од ментор

> **The mentor's side of subject enrollment.** Once a candidate is `FINAL_ACCEPTED`, their
> mentor picks the candidate's subjects for the semester and signs them — the `Потпис`
> column of the existing FINKI student screen, from the mentor's end.
>
> **Receives:** `FINAL_ACCEPTED`. **Hands on:** a signed subject list per semester.
> **Source:** the КНИ accreditation elaborate (`docs/sources/kni_doktorski_elaborat.pdf`), pages 17–24 —
> **not the Правилник**. The elaborate defines the catalogue; cite its table, not an article.

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ✅ | T6.1 | `professor` table; `mentor` becomes a role referencing it (person ≠ accredited ментор) | M | — | `V22` |
| ✅ | T6.2 | `course` + `course_teacher`; `code` nullable — four courses in the source have none | M | T6.1 | `V22` |
| ✅ | T6.3 | Seed 51 наставници, 71 предмети, 129 ангажмани from Табели 6.1, 6.2.1–6.2.3, 7.1 | L | T6.2 | `V23` |
| ✅ | T6.4 | `student_course_enrolment` + four guard triggers (gate, semester, freeze, no-delete) | M | T6.3 | `V24` |
| ✅ | T6.5 | Mentor screen: pick subjects for a `FINAL_ACCEPTED` candidate, four grouped pickers | L | T6.4 | `MentorController`, `mentor/subjects.html` |
| ✅ | T6.6 | Sign / sign-all / withdraw, with actor + timestamp; signed rows frozen in the DB | M | T6.5 | `SubjectEnrolmentService` |
| ✅ | T6.7 | The four selection rules — pure domain + DB triggers + council-review view | M | T6.6 | `V25`, `SelectionRules` |
| ☐ | T6.8 | The Совет's review workflow for cross-programme choices (rule 4 is only surfaced) | M | T6.7 | — |

**⚠️ Notes**
- **Gate:** the mentor may act from `FINAL_ACCEPTED` (decided 2026-09-23), not `ENROLLED`.
- **The mentor picks *and* signs** — there is no candidate-side selection step in this slice.
- **Selection rules are enforced twice**, in `SelectionRules` (pure domain, no Spring or DB)
  and again in V25's triggers. Rules 2 and 3 are upper bounds and fire as a subject is
  added; **rule 1 is a lower bound so it can only be checked at signing** — a selection with
  one elective is in progress, not in violation. Rule 4 is a review obligation, not a bar:
  `selection_needing_council_review` surfaces it and T6.8 would act on it.
- **Задолжителни предмети are outside every rule** — nobody chooses them, so counting their
  teachers would let a selection satisfy rule 1 with no real choice made.
- **Four courses carry no code in the source** and one (`Статистички методи во истражување`)
  appears only in Табела 7.1, in no catalogue. Codes are NULL — **do not invent them.**
- **`КНИ-С40` is missing from Табела 7.1**; its teacher comes from the course-description
  annex instead. Cited in `V23`.

---

## Cross-cutting

> Not owned by a slice. Small, and each one is visible in a demo.

| ☐ | # | Task | Size | Blocked by | Files |
|---|---|---|---|---|---|
| ☐ | **TX.1** | **Take the remaining flash messages through i18n.** 10 hardcoded Macedonian strings survive in 4 controllers — `CandidateApplicationController` (4: lines 90, 101, 116, 129), `AdminController` (3: lines 39, 49, 61), `MentorController` (1: line 46), `CallController` (2: lines 80, 91). `RegistrationController` already does this correctly with `errorKey` — **copy its pattern** | M | — | `web/**`, `messages*.properties` ⚠️ shared |
| ☐ | **TX.2** | **Friendly "disallowed document format" message.** The FK rejects it, but the user sees a raw database error | S | — | `web/candidate/` |
| ☐ | **TX.3** | **Stop surfacing raw `e.getMessage()` to users** — several controllers pass exception text straight to the view. Related to TX.1 and TX.2 | M | TX.1 | `web/**` |
| ☐ | **TX.4** | **Status history timeline** on the candidate's application detail. `application_status_change` already holds every step with actor and timestamp; nothing displays it | S | — | `web/candidate/`, `templates/candidate/` |
| ☐ | **TX.5** | **`@WebMvcTest` coverage for the new screens.** `HomeControllerTest`, `StudyProgramControllerTest`, `CandidateAppealControllerTest` and `AppealControllerTest` exist; the конкурс, mentor and candidate-application screens have none | M | per slice | `src/test/java/.../web/` |
| ☐ | **TX.6** | **Let `SYSTEM_ADMIN` edit a конкурс, and let a `DRAFT` конкурс's рокови be edited.** The admin tools edit applications but not конкурси; and a конкурс's five deadlines cannot be changed after creation even while it is still `DRAFT` and nobody has applied | M | — | `web/call/`, `web/admin/`, `templates/call/` |
| ☐ | **TX.8** | **A студентско досие outlives its enrollment.** `SYSTEM_ADMIN` can move an application out of `ENROLLED` and `doctoral_student` stays — V6 guard 3 checks the status only at INSERT. Leaves a матичен број on an application that is not enrolled. **Read `open-regulatory-questions.md` #5 first: what the досие should do is genuinely unanswered** | M | — | `db/migration/`, `service/impl/` |
| ☐ | **TX.9** | **Nothing scopes a `COORDINATOR` to a programme.** Any координатор may affix the Art. 32(2) `HEAD` signature to *any* договор in the system, and the same gap will apply to Slice 3's academic-review screens. **Not a quick fix: no coordinator↔programme link exists** in the model or the schema, so this is modelling work before it is authorization work | **L** | — | `model/`, `db/migration/`, `service/impl/` |
| ☐ | **TX.10** | **`application.status` can drift apart from the records that describe it.** `eligibility_outcome` and `doctoral_student` are both written beside a status change and then never re-checked, so an out-of-band edit desyncs them: an application can be missing from *both* `/council/queue` and `/council/decided`, or appear in both at once. Same family as **TX.8** — read that and `open-regulatory-questions.md` #5 together | M | — | `db/migration/`, `service/impl/` |
| ☐ | **TX.11** | **A конкурс's lifecycle cannot be stepped back, at all.** V15 permits four forward steps and carries no `app.admin_override` hatch, so undoing an accidental archive needs `ALTER TABLE ... DISABLE TRIGGER`. Hit for real on 2026-09-03. **Read `open-regulatory-questions.md` #7 first** — whether reversal is allowed, and how far, is unanswered; `call` also has no status history to audit one with | M | — | `db/migration/`, `service/impl/`, `web/call/` |
| ☐ | **TX.12** | **`prior_education` has no database guard at all.** The DRAFT-only rule for adding, editing and deleting a prior study lives solely in `CandidateApplicationServiceImpl.requireDraft` — the table has only a touch trigger. These rows are what U1 and U2 are computed from (Art. 21), so editing one after submission rewrites the basis of a decision | M | — | `db/migration/`, `service/impl/` |
| ☐ | **TX.7** | **Make the mentor's consent screen readable.** One flat row per candidate with a stage dropdown, and a second table of recorded consents that does not say *whose* they are | M | — | `web/mentor/`, `templates/mentor/` |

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
    and so does Art. 20(4) via `call_publication_lead_ck`. Expect the DB to refuse an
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

---

## Appendix — coverage against the professor's specification

Checked line by line against `docs/sources/professor-spec.pdf`. This is the "did we meet the spec"
audit, as distinct from "what do I build next" above. Legend: ✅ done · 🟡 partial · ❌ not started.

### Актери

| Actor | Role code | State |
|---|---|---|
| Кандидат | `CANDIDATE` | ✅ registers, applies, uploads, tracks |
| Координатор на студиска програма | `COORDINATOR` | 🟡 full конкурс setup (Slice 0 ✅); academic-review screens missing → Slice 3 |
| Ментор | `MENTOR` | ✅ sees candidates, grants Art. 31 consent |
| Стручен совет за докторски студии | `DOCTORAL_BOARD` | ✅ board area for confirm/publish of final lists (`/board/**`) |
| Систем администратор | `SYSTEM_ADMIN` | ✅ role switching, edit/delete/force status |
| Административна служба | `ADMIN_OFFICE` | 🟡 transitions exist, no screens → Slice 2 |
| Совет на студиска програма | `SP_COUNCIL` | 🟡 transitions exist, no screens → Slice 3, 4 |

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
| рокови (сите пет) | ✅ ordered and enforced |
| **други елементи** | ✅ `call.other_elements` (V15) |

**Lifecycle** `draft → published → active → closed → archived`: ✅ all five valid, the four
forward steps enforced as the only legal ones (V15), and all driveable from the screen ·
❓ whether a superseded
*published* конкурс must be retained as a distinct version is still open
(`open-regulatory-questions.md` #3).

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
| внес на податоци за претходно образование | ✅ |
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
| Администратор/служба: комплетност на документи | 🟡 rule enforced; no screen → **Slice 2** |
| Координатор: соодветност, просек, критериуми, ментор | 🟡 `EligibilityService` computes; no screen → **T3.5** |
| исход ELIGIBLE / ELIGIBLE_WITH_EXCEPTION / INELIGIBLE | ✅ computed and recorded |
| структурирана причина за одбивање | ✅ all seven reason codes, FK-enforced |

### Листи · Приговори · Конечна листа · Запишување

| Area | State |
|---|---|
| Preliminary lists, anonymised by шифра | 🟡 schema + immutability done; no screens → **Slice 3** |
| Appeals — submit | ✅ candidate files тип, образложение and прилози; рок enforced by V16 |
| Appeals — decide, finality | ✅ council inbox + decide screen; ruled once, irreversibly (Art. 28(3)) |
| Final list by the Стручен совет | ✅ board screen + service implemented; confirm and publish flow complete |
| Enrollment, contract, three signatures, dossier | 🟡 schema done; no screens → **Slice 5** |
| Following one's own application status | ✅ shown on list and detail; a history timeline would be better → **TX.4** |

### Foundations — done, do not rebuild

| Thing | Where |
|---|---|
| Database V1–V16, every rule enforced, each migration citing its article | `src/main/resources/db/migration/` |
| Eligibility rules U1–U5 — pure Java, no Spring, no DB | `eligibility/` |
| `EligibilityService` — runs the rules, records the result | `service/` |
| `ApplicationTransitionService` — **the only legal way to change status** | `service/` |
| Login + seven roles + `CurrentUser` | `config/SecurityConfig` |
| Self-registration (already fully i18n'd) | `service/RegistrationService`, `web/RegistrationController` |
| 16 entities + repositories | `model/`, `repository/` |
| Document upload, local disk | `service/DocumentStorage` + `impl/LocalDiskDocumentStorage` |
| Конкурс setup: create, Art. 20(5) fields, programmes, documents, mentors, full lifecycle | `service/CallService`, `service/MentorService`, `web/call/` |
| Mentor consent (Art. 31) | `service/MentorService`, `web/mentor/` |
| Administration — role switch, force status, edit/delete | `service/AdminService`, `web/admin/` |
| Layout, FINKI theme, MK/EN i18n | `templates/fragments.html`, `static/css/app.css` |
| Demo data — 2 programmes, an open конкурс, an accredited mentor, 7 accounts | `config/DevDataSeeder` |
| 15 test classes, 126 tests | `src/test/java/` |
