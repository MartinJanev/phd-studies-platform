# Work split — five parallel slices

For the team. Read `onboarding.md` first (what the project is, how to run it). This file
is about **who builds what**, and how to build it so five people don't collide.

## What a "vertical slice" means

A **vertical slice** is one complete user-facing feature cut through *every* layer of the
app, top to bottom:

```
    screen (Thymeleaf template)          ← what the user sees
        ↓
    controller (@Controller)             ← handles the click / form post
        ↓
    service (@Service)                   ← the operation, transactional
        ↓
    repository (JpaRepository)           ← reads/writes rows
        ↓
    database (already built)             ← constraints + guards enforce the rules
```

The opposite is a *horizontal* slice — "one person does all the entities, another does all
the templates." **Don't do that.** Horizontal splits mean nobody's work runs until
everyone's does, and everyone edits the same files.

With vertical slices, each person owns a feature that **works end to end on its own**, and
they mostly touch **their own files**. Merge conflicts become rare.

## The ground rules (so five people can work at once)

1. **Branch per task**, PR into `main`, one reviewer. Never commit to `main`.
2. **Own your package.** Put your controllers/templates in your own folder (below). Shared
   files — `fragments.html`, `app.css`, `messages*.properties`, `SecurityConfig` — are the
   collision risk: keep edits there small and tell the others.
3. **Never hardcode user-facing text.** Add a key to all three `messages*.properties`
   files and use `#{key}` in the template.
4. **Never change status with a repository `save()`.** Always go through
   `ApplicationTransitionService` — the database rejects anything else, and it writes the
   audit row for you.
5. **Never invent a rule.** If the Правилник is ambiguous, add it to
   `open-regulatory-questions.md` and ask, don't guess.
6. **Every new migration is a new file** (`V10__`, `V11__`, …). Never edit an applied one.
   Coordinate numbers in the group chat to avoid two people claiming `V10`.

## What already exists (don't rebuild it)

- **Database, V1–V9** — the whole admissions lifecycle, all constraints tested.
- **Eligibility rules** (`eligibility/`) — pure U1–U5 logic + `EligibilityService` that
  evaluates an application and records the result.
- **Transition guard** (`ApplicationTransitionService`) — the only way to change status.
- **Login + roles** (`SecurityConfig`, `app_user`) — `CurrentUser` gives you the logged-in
  user and their `ActorRole`.
- **Entities/repos** for: StudyProgram, Call, CallStudyProgram, Candidate, Application,
  PriorEducation, ApplicationConditionResult, AppUser.
- **Web skeleton** — layout fragments, FINKI theme, i18n (MK default, `?lang=en`).

Each slice below will need to **add the entities/repositories for its own tables** — those
are listed per slice.

---

# The five slices

Ordered by the workflow. Slice 1 is the foundation others read from, so start it first if
you can.

## Slice 1 — Candidate portal (кандидат)

**The richest slice — the whole reason the system exists.**

Screens: register/sign in · fill in the application (personal details, study programme,
proposed mentor, research interest) · add prior education rows · upload documents · submit
· track status · file an appeal.

- **Tables/entities to add:** `application_document` (+ `document_type`,
  `allowed_document_format`, `call_study_program_required_document` are lookups you read),
  `appeal`, `appeal_document`.
- **Services:** create/save a draft application, attach documents, submit.
- **Key rules the DB will enforce for you:**
  - submission blocked unless every mandatory document is attached (V5),
  - submission blocked outside the конкурс window (V1),
  - шифра/код assigned on submit and immutable after (V1),
  - one application per candidate per programme (V1).
- **Use:** `ApplicationTransitionService` for `DRAFT → SUBMITTED` (role `CANDIDATE`).
- **Package:** `web/candidate`, templates `templates/candidate/`.

## Slice 2 — Administrative review (административна служба)

Screens: queue of submitted applications · open one · check documents for completeness ·
pass it on to academic review, or mark it ineligible with a reason.

- **Tables/entities:** mostly reads Slice 1's; add a read view for the document checklist.
- **Transitions owned:** `SUBMITTED → UNDER_ADMINISTRATIVE_REVIEW`,
  `UNDER_ADMINISTRATIVE_REVIEW → UNDER_ACADEMIC_REVIEW`,
  `UNDER_ADMINISTRATIVE_REVIEW → INELIGIBLE` (requires reason `INCOMPLETE_DOCUMENTS`).
- **Role:** `ADMIN_OFFICE`. **Package:** `web/review`, templates `templates/review/`.

## Slice 3 — Academic review, eligibility & ranking (совет на студиската програма)

Screens: applications awaiting academic review · view the computed eligibility (U1–U3 are
auto-computed — call `EligibilityService`) · record the human decisions (U4
appropriateness, U5 additional conditions) · see the outcome · rank the eligible
candidates · produce the preliminary lists.

- **Tables/entities:** `admission_list`, `admission_list_entry` (V7).
- **Services:** wrap `EligibilityService`; a ranking service; publishing a list.
- **Key rules:** a published list is **immutable** (V7) — publishing is one-way without an
  explicit administrative override; entries must belong to the list's programme.
- **Transitions owned:** `→ ELIGIBLE`, `→ INELIGIBLE` (with reason), `→ RANKED`,
  `→ PRELIMINARY_ACCEPTED`, `→ PRELIMINARY_REJECTED`.
- **Role:** `SP_COUNCIL`. **Package:** `web/council`, templates `templates/council/`.

## Slice 4 — Appeals & final list (совет + Стручен совет)

Screens: incoming appeals · review one with its evidence · decide (accepted / partially /
rejected) · then the Board screen: submitted preliminary lists → confirm the final list →
publish it (anonymised, by шифра).

- **Tables/entities:** `appeal` decision side (Slice 1 builds the filing side — **agree the
  entity between you**), `admission_list` of type `FINAL`.
- **Key rules:** an appeal decision is **final** and cannot be changed once recorded (V8);
  the published list shows шифра/код and **never** a name (V7); only the Board authors
  `FINAL_*` statuses.
- **Transitions owned:** `APPEAL_SUBMITTED → PRELIMINARY_ACCEPTED/REJECTED` (council),
  `→ FINAL_ACCEPTED`, `→ FINAL_REJECTED` (board).
- **Roles:** `SP_COUNCIL`, `DOCTORAL_BOARD`. **Package:** `web/appeals`, `web/board`.

## Slice 5 — Mentors, enrollment & contract

Two related halves; one person can hold both because they share the mentor tables.

Screens: manage the accredited-mentor list per конкурс with slot counts · mentor gives
initial/final consent · then: accepted candidate confirms enrollment → generate the study
contract → collect the three signatures → open the student dossier.

- **Tables/entities:** `mentor`, `call_study_program_mentor`, `mentor_consent`,
  `study_contract`, `study_contract_signature`, `doctoral_student`.
- **Key rules:** acceptance is blocked beyond mentor capacity *or* programme slots (V3);
  enrollment needs the mentor's **final** consent (V3) **and** all three contract
  signatures (V6); a dossier opens only for an `ENROLLED` application.
- **Transitions owned:** `FINAL_ACCEPTED → ENROLLED` (role `CANDIDATE`).
- **Package:** `web/mentor`, `web/enrollment`.

---

## How to build a slice (the pattern to copy)

1. **Entity** in `model/` — mirror the table exactly; run the tests, `ddl-auto=validate`
   will tell you if a column or type is wrong.
2. **Repository** in `repository/` — extend `JpaRepository`, add the finders you need.
3. **Service** in `service/` (interface) + `service/impl/` — annotate `@Transactional`.
   For a status change, call `ApplicationTransitionService`.
4. **Controller** in `web/<yourarea>/` — `@GetMapping` returns a view name;
   `@PostMapping` handles the form then redirects.
5. **Template** in `templates/<yourarea>/` — start from an existing one; all text via
   `#{keys}`.
6. **Tests** — a `@WebMvcTest` for the screen, and a Testcontainers test for anything that
   touches a DB rule. Every rejection path gets a test; those are the ones that matter.

**Careful with `@Transactional`:** never let one public method of a service call another
public method of the *same* service — that bypasses Spring's proxy and silently drops the
transaction. Delegate to a private method instead. (This exact bug cost us an afternoon;
see the commit for `ApplicationTransitionService`.)

## Suggested order if people finish at different speeds

Slice 1 first (everything else reviews what it produces) → 2 and 3 in parallel → 4 → 5.
Slice 5's mentor half can start any time; its enrollment half needs 4's `FINAL_ACCEPTED`.
