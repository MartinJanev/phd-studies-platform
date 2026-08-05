# Work split — who builds what

**Who this is for:** the five of us building this. Read it end to end before you start;
it is written so a human can follow it without asking anyone.

**Before this file:** [`../../README.md`](../../README.md) (how to run the app) and
[`onboarding.md`](onboarding.md) (what the project is, current state).

---

## 1. Get set up (30 minutes, do this first)

1. **Install:** Java 17, Docker Desktop, and Git. On macOS also `brew install poppler` if
   you want to read the PDFs in `docs/`.
2. **Clone and run the tests** — this proves your machine is ready:
   ```sh
   git clone https://github.com/avonamolos/phd-admissions.git
   cd phd-admissions
   export JAVA_HOME="$(/usr/libexec/java_home -v 17)"   # macOS; see README for Linux/Windows
   ./mvnw test
   ```
   Docker must be running. Expect ~55 tests green in a couple of minutes. If you get
   *"Could not find a valid Docker environment"*, that is a known Docker-version issue —
   see the note in `CLAUDE.md` under Commands, not a problem with your setup.
3. **Run the app** with demo data (README has the full command) and log in as `ana` /
   `lozinka`. Click through *Мои пријави* → create a draft → add prior education →
   submit. **That flow is Slice 1, and it is the example you will copy.**
4. **Read the code you just used**, in this order — about 20 minutes:
   - `web/candidate/CandidateApplicationController.java`
   - `service/impl/CandidateApplicationServiceImpl.java`
   - `templates/candidate/application-detail.html`

---

## 2. What a "vertical slice" means

A **vertical slice** is one complete feature cut through *every* layer, top to bottom:

```
    Thymeleaf template     what the user sees        templates/<area>/
           ↓
    @Controller            handles clicks and forms  web/<area>/
           ↓
    @Service               the operation, in a transaction   service/ + service/impl/
           ↓
    JpaRepository          reads and writes rows     repository/
           ↓
    PostgreSQL             constraints + triggers enforce the regulations  (already built)
```

The alternative — a **horizontal** split, "you do all the entities, you do all the
templates" — is what we are deliberately *not* doing. With a horizontal split nothing
works until everyone finishes, and five people edit the same files all day.

With vertical slices **your feature runs on its own**, and you mostly touch **your own
folder**. That is the whole reason we can work in parallel.

---

## 3. Ground rules

**Git**
- Branch for every task: `git checkout -b feature/short-name`. **Never commit to `main`.**
- Open a pull request on GitHub. **Review always goes to @avonamolos** — `.github/CODEOWNERS`
  is `* @avonamolos`, so she is requested automatically and is the only approver. Nothing
  merges to `main` without her.
- Keep a PR under ~30 changed files. Big PRs do not get reviewed properly.
- Write commit messages that explain *why*, not just what. Our history is the project's
  memory.

**Code**
- **Own your folder.** Your controllers go in `web/<yourarea>/`, your templates in
  `templates/<yourarea>/`. Do not put files in someone else's folder.
- **Shared files are the collision risk:** `fragments.html`, `app.css`,
  `messages*.properties`, `SecurityConfig.java`. Keep edits there small and tell the group
  chat when you touch one.
- **Never hardcode text a user can see.** Add a key to all three
  `messages*.properties` files and use `#{your.key}` in the template. Macedonian is the
  default; English is the second bundle.
- **Never change an application's status with `save()`.** Always
  `ApplicationTransitionService`. The database will reject anything else anyway, and the
  service writes the audit row for you.
- **Never hardcode a role. Take it from `CurrentUser`.** This one matters more than it
  looks — read the box below.
- **Never invent a rule.** If the Правилник is unclear, add the question to
  `open-regulatory-questions.md` and ask the professor. Do not guess — these are legal acts.

**Migrations**
- Every schema change is a **new file**: `V15__something.sql`, `V16__…`. **V1–V14 are
  applied; the next free number is V15.** (There is no V13 — it was skipped while
  numbering and never existed. Nothing is missing.)
- **Never edit a migration that has already been applied** — Flyway checksums them and will
  refuse to start.
- **Claim your number in the group chat** before you write it, so two people don't both
  create `V15`.
- Cite the article of the Правилник your migration enforces, in a header comment. Every
  existing migration does.

### ⚠️ The rule that keeps us un-stuck: never hardcode a role

```java
// ✅ DO THIS — adapts automatically if we change who is responsible
transitions.transition(id, ApplicationStatus.ELIGIBLE,
                       currentUser.role().orElseThrow(),
                       currentUser.requireUsername());

// ❌ NOT THIS — freezes the decision into your code
transitions.transition(id, ApplicationStatus.ELIGIBLE, ActorRole.SP_COUNCIL, user);
```

**Why.** The professor's document is genuinely contradictory about who performs the
academic review. The validation section gives *соодветност, просек, дополнителни
критериуми* to the **КООРДИНАТОР**; the use-case list gives *академска проверка, оцена на
исполнетост на услови, рангирање* to the **СОВЕТ**; and the workflow (Фаза 3) says
*"Совет/комисија"* and never mentions the coordinator at all. The same ambiguity applies
to who creates a конкурс.

So **both roles are currently permitted**, and the question is left open on purpose.

If you take the role from `CurrentUser`, settling it later costs:
- one migration deleting rows from `allowed_transition`, and
- one line in `SecurityConfig`.

If you hardcode it, settling it costs **an edit everywhere you hardcoded it** — across
several slices, done by several people, found by grep and hope.

**How it will actually be settled:** every transition records the role that performed it,
so after real use we can just look:

```sql
SELECT actor_role, to_status, count(*)
  FROM application_status_change GROUP BY 1, 2;
```

That answers "who really does this" from evidence rather than from re-reading an ambiguous
document. Your job is only to make sure that answer stays cheap to act on.

**The two exceptions**, where the role is not ambiguous and hardcoding is fine: a candidate
acting on their own application (`ActorRole.CANDIDATE`), and the administrative override
(`ActorRole.SYSTEM_ADMIN`). Everything else comes from `CurrentUser`.


---

## 4. What already exists — do not rebuild it

| Thing | Where | What it does for you |
|---|---|---|
| Database, V1–V14 | `src/main/resources/db/migration/` | The whole admissions lifecycle, every rule enforced. Next free number: **V15** (there is no V13; it was skipped) |
| Eligibility rules U1–U5 | `eligibility/` | Pure Java, no database. Give it prior education + thresholds, get an outcome |
| `EligibilityService` | `service/` | Runs those rules for an application and saves the result |
| `ApplicationTransitionService` | `service/` | The **only** legal way to change status |
| Login + roles | `config/SecurityConfig` | Form login, **seven** roles, `CurrentUser` gives you who is signed in |
| Self-registration | `service/RegistrationService`, `web/RegistrationController` | Candidates create their own account |
| Entities + repositories | `model/`, `repository/` | StudyProgram, Call, CallStudyProgram, CallStudyProgramRequiredDocument, Candidate, Application, PriorEducation, ApplicationConditionResult, AppUser, **ApplicationDocument, DocumentType, Mentor, CallStudyProgramMentor, MentorConsent** |
| Document upload | `service/DocumentStorage` + `impl/LocalDiskDocumentStorage` | Files on local disk; swap the bean to change that |
| Конкурс management | `service/CallService`, `web/call/` | Create a конкурс, add programmes, publish |
| Mentors + consent | `service/MentorService`, `web/mentor/` | Accreditation, slots, Art. 31 consent |
| Administration | `service/AdminService`, `web/admin/` | Role switching, force a status, edit/delete |
| Layout, theme, i18n | `templates/fragments.html`, `static/css/app.css` | FINKI colours, nav, MK/EN switch |
| Demo data | `config/DevDataSeeder` | Two programmes, an open конкурс, an accredited mentor, seven accounts |

Each slice adds the entities for **its own** tables — listed per slice below. **The bolded
entities above already exist**, so if a slice below tells you to create one, read it as
"check it, then move on to the next step".

---

## 5. The five slices

Roughly equal in size. Slice 1 is **already built** — it is your reference.

### ✅ Slice 1 — Candidate portal *(done; read it as the example)*

Actor: **Кандидат**. Built: self-registration, list my applications, create a draft, add
prior education (просек per cycle), propose an accredited mentor, **upload documents against
the конкурс's required-document checklist**, delete a draft, and submit — where the submit
is refused, by the database, if a required document is missing.

Still to do inside this slice: **filing an appeal** (V8 — coordinate with whoever takes
Slice 4; you share the `Appeal` entity, so agree who writes it).

---

### Slice 2 — Administrative review

**Actor:** Административна служба (`ADMIN_OFFICE`). **Login:** `sluzba` / `lozinka`.

**The job in one sentence:** when a candidate submits, someone from the office checks that
the paperwork is complete, then either passes it to the academic reviewers or rejects it
as incomplete.

**Screens to build**
1. **Queue** — a table of applications with status `SUBMITTED`, showing шифра, programme
   and submission date, newest first. Each row links to the detail screen.
2. **Detail** — the candidate's data, their prior education, and the list of documents,
   each marked present or missing against what the конкурс requires. Two buttons:
   *"Премини на академска проверка"* and *"Одбиј — некомплетна документација"*.

**Build order**

> ✅ **Steps 1 and 2 are already done** — Slice 1's document upload needed them.
> `ApplicationDocument`, `DocumentType`, `CallStudyProgramRequiredDocument` and their
> repositories all exist, and `CandidateApplicationServiceImpl` already computes
> required-vs-attached (that is what drives the candidate's checklist, and what
> `MissingDocumentsException` reports). **Read it and reuse it — do not write it again.**
> You start at step 3.

1. ~~`ApplicationDocument` entity + repository (table `application_document`, V5).~~ Done.
2. ~~A read query for "documents required by this конкурс vs documents attached" — the
   required list is `call_study_program_required_document`.~~ Done — reuse the existing one.
3. `AdministrativeReviewService` — two methods, each calling `ApplicationTransitionService`.
4. Controller in `web/review/`, templates in `templates/review/`.
   (`SecurityConfig` already routes `/review/**` to `ADMIN_OFFICE`, `COORDINATOR`,
   `SP_COUNCIL`.)

**Transitions you own** (role `ADMIN_OFFICE`):
```java
transitions.transition(id, ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW, ActorRole.ADMIN_OFFICE, user);
transitions.transition(id, ApplicationStatus.UNDER_ACADEMIC_REVIEW,       ActorRole.ADMIN_OFFICE, user);
transitions.transition(id, ApplicationStatus.INELIGIBLE, ActorRole.ADMIN_OFFICE, user,
                       RejectionReason.INCOMPLETE_DOCUMENTS, "недостасува CV");   // reason REQUIRED
```

**The database already guarantees:** a rejection to `INELIGIBLE` without a reason code is
refused; only these three moves are legal for your role; every change is audited.

**Done when:** you can take a submitted application to academic review *or* reject it with
a reason, and `application_status_change` shows both steps with your username.

---

### Slice 3 — Academic review, eligibility and ranking

**Actor:** Совет на студиската програма (`SP_COUNCIL`). **Login:** `sovet` / `lozinka`.
*The most interesting slice — this is where the Правилник's rules actually decide someone's
future.*

**The job:** decide whether each candidate meets conditions U1–U5, rank those who do, and
publish the two preliminary lists.

**Screens to build**
1. **Review queue** — applications with status `UNDER_ACADEMIC_REVIEW`.
2. **Eligibility screen** — the heart of it. Show the computed facts (total ECTS, the
   worst per-cycle GPA, whether English is proven) with U1/U2/U3 already decided by
   `EligibilityService`. Then two radio groups for the human decisions: **U4** —
   *соодветност на претходните студии*, and **U5** — additional conditions. Save → the
   overall outcome appears: ELIGIBLE / ELIGIBLE_WITH_EXCEPTION / INELIGIBLE.
3. **Ranking** — the eligible candidates for one programme, with a rank number per row.
4. **Preliminary lists** — build the two lists (admitted, and not-meeting-conditions),
   preview them, then publish. **Publishing is one-way.**

**Build order**
1. Call the existing service — do not re-implement the rules:
   ```java
   var evaluation = eligibilityService.evaluateAndRecord(
           applicationId, EnglishProofStatus.PROVEN, HumanDecision.APPROVED,
           HumanDecision.APPROVED, currentUser.requireUsername());
   ```
2. `AdmissionList` + `AdmissionListEntry` entities (V7).
3. `RankingService`, `AdmissionListService` (build, preview, publish).
4. Controller in `web/council/`, templates in `templates/council/`.

**Transitions you own:** `→ ELIGIBLE`, `→ INELIGIBLE` (needs a reason), `→ RANKED`,
`→ PRELIMINARY_ACCEPTED`, `→ PRELIMINARY_REJECTED`.

**The database already guarantees:**
- You cannot mark someone ELIGIBLE while a condition is unmet or still pending.
- `ELIGIBLE_WITH_EXCEPTION` is only possible on U2, and only where that programme actually
  grants the Art. 21 7.50 exception.
- **A published list cannot be changed** — not the list, not its rows. That is Art. 29(3).
- You cannot accept more candidates than there are places, or than the mentor has slots.

**Done when:** a submitted application can be evaluated, ranked, and appear on a published
preliminary list identified **only by its шифра**.

---

### Slice 4 — Appeals and the final list

**Actors:** Совет (`SP_COUNCIL`) and Стручен совет за докторски студии (`DOCTORAL_BOARD`).
**Logins:** `sovet` and `strucen` / `lozinka`.

**The job:** a candidate who was rejected appeals; the council decides; then the Board
confirms and publishes the final list for the whole University.

**Screens to build**
1. **Appeal inbox** (council) — appeals awaiting a decision, with the candidate's
   образложение and any attached evidence.
2. **Decide an appeal** — accept / partially accept / reject, with a written rationale.
   **Warn the user before they save: this decision is final and cannot be undone** (Art.
   28(3), and the database enforces it).
3. **Board screen** — the preliminary lists per programme, a *"Утврди конечна листа"*
   action, and publication.

**Build order**
1. `Appeal` + `AppealDocument` entities (V8). **Coordinate with whoever finishes Slice 1's
   appeal-filing screen** — you share the `Appeal` entity; agree who writes it.
2. `AppealService` (decide) and `FinalListService` (confirm + publish).
3. Controllers in `web/appeals/` and `web/board/`.

**Transitions you own:** council — `APPEAL_SUBMITTED → PRELIMINARY_ACCEPTED` or
`→ PRELIMINARY_REJECTED`; board — `→ FINAL_ACCEPTED`, `→ FINAL_REJECTED`.

**The database already guarantees:** an appeal decision, once recorded, cannot be changed
or cleared; only the Board can author a `FINAL_*` status; the published list shows the
шифра and never a name.

**Done when:** a rejected candidate can appeal, the council can decide once and only once,
and the Board can publish an anonymised final list.

---

### Slice 5 — Mentors, enrollment and the study contract

**Actors:** Ментор, координатор, and the candidate at the end.

**The job:** two halves. First, manage which mentors are accredited for a конкурс and how
many students each can take, plus their consent. Second, turn an accepted candidate into an
enrolled doctoral student with a signed contract.

**Screens to build**
1. **Mentor list per конкурс** — add/remove accredited mentors, set slots per mentor, see
   how many are used.
2. **Consent** — mentor grants *initial* consent when a candidate applies, and *final*
   consent after they are accepted (Art. 31).
3. **Enrollment** — candidate with `FINAL_ACCEPTED` confirms; generate the contract;
   collect the three signatures (студент, раководител, декан); open the student dossier.

**Build order**

> ✅ **The mentor half is largely built.** `Mentor`, `CallStudyProgramMentor` and
> `MentorConsent` entities exist, `MentorService` exists, and `web/mentor/` +
> `templates/mentor/candidates.html` let a mentor see their proposed candidates and grant
> Art. 31 consent. `DevDataSeeder` accredits a demo mentor for both programmes.
> **What is still missing on that half is the *screen* for a coordinator to accredit
> mentors and set slots per mentor** — the table and the capacity trigger are there, but
> nothing in the UI writes them (see `spec-coverage.md`). Your real work is that screen
> plus all of the enrollment half.

1. ~~`Mentor`, `CallStudyProgramMentor`, `MentorConsent` entities (V3).~~ Done.
2. ~~`MentorService` (accreditation + slots + consent).~~ Exists — extend it rather than
   replacing it.
3. **Accreditation screen** for the coordinator: add/remove accredited mentors on a
   конкурс, set slots each, show how many are used.
4. `StudyContract`, `StudyContractSignature`, `DoctoralStudent` entities (V6).
5. `EnrollmentService`; controller in `web/enrollment/`.

**Transition you own:** `FINAL_ACCEPTED → ENROLLED` (role `CANDIDATE`).

**The database already guarantees:** acceptance is blocked past mentor capacity *or*
programme places; enrollment requires the mentor's **final** consent *and* all three
signatures; a dossier can only open for an enrolled application; matriculation numbers are
unique.

**Done when:** an accepted candidate can enrol, and `doctoral_student_full` shows them
linked to programme, mentor and конкурс.

---

## 6. How to build a slice — the pattern, with real code

Copy this shape from Slice 1.

**1. Entity** (`model/Thing.java`) — mirror the table exactly.
```java
@Entity @Table(name = "application_document")
@Getter @Setter @NoArgsConstructor
public class ApplicationDocument {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Column(nullable = false, length = 32)
    private String documentTypeCode;
    // …
}
```
If a column or type is wrong, `./mvnw test` tells you immediately — the app refuses to
start when entities and schema disagree. That is a feature.

**2. Repository** (`repository/ThingRepository.java`)
```java
public interface ApplicationDocumentRepository extends JpaRepository<ApplicationDocument, Long> {
    List<ApplicationDocument> findByApplicationId(Long applicationId);
}
```

**3. Service** — interface in `service/`, implementation in `service/impl/`.
```java
@Service
public class AdministrativeReviewServiceImpl implements AdministrativeReviewService {

    @Override
    @Transactional
    public void passToAcademicReview(Long applicationId, String actorUser) {
        transitions.transition(applicationId, ApplicationStatus.UNDER_ACADEMIC_REVIEW,
                               ActorRole.ADMIN_OFFICE, actorUser);
    }
}
```

**4. Controller** (`web/<area>/`) — GET returns a view name, POST does the work and
redirects.
```java
@Controller
@RequestMapping("/review")
public class ReviewController {

    @GetMapping("/queue")
    public String queue(Model model) {
        model.addAttribute("applications", service.submittedApplications());
        return "review/queue";
    }

    @PostMapping("/{id}/to-academic")
    public String toAcademic(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            service.passToAcademicReview(id, currentUser.requireUsername());
        } catch (TransitionNotAllowedException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/review/queue";
    }
}
```
**Always take the acting user from `CurrentUser`, never from a form field** — otherwise
someone could claim to be another person, and the audit trail would lie.

**5. Template** (`templates/<area>/`) — copy an existing one for the layout.
```html
<!DOCTYPE html>
<html xmlns:th="http://www.thymeleaf.org" lang="mk">
<head th:replace="~{fragments :: head}"></head>
<body>
<nav th:replace="~{fragments :: nav}"></nav>
<main class="container">
    <h1 th:text="#{review.queue.heading}">Queue</h1>
    <p class="error" th:if="${error}" th:text="${error}"></p>
    <table>
        <tr th:each="a : ${applications}">
            <td th:text="${a.applicationCode}"></td>
            <td th:text="#{'status.' + ${a.status}}"></td>
        </tr>
    </table>
</main>
</body>
</html>
```

**6. Tests** — two kinds:
- `@WebMvcTest` for the screen (fast, no database) — see `StudyProgramControllerTest`.
- `@SpringBootTest` + Testcontainers for anything touching a database rule — see
  `CandidateApplicationServiceTest`.

**Test the rejections, not just the happy path.** An untested rejection is where bugs hide;
ours are what get audited.

---

## 7. Pitfalls that have already bitten us

- **`@Transactional` and self-invocation.** Never let one public method of a service call
  another public method of the *same* service. Spring's transaction handling works through
  a proxy, and an internal call skips it — the transaction silently does not happen. Put
  the shared code in a `private` method and call that. *(This cost us an afternoon; it
  made the transition guard reject everything.)*
- **Two tests passed for the wrong reason** because of that bug: they expected a rejection
  and got one, just not the rejection they meant. If a test asserting failure passes,
  check *why* it failed.
- **Hibernate flushes before native queries**, which can push a half-updated row into the
  database and trip a constraint. If you see a constraint fire at a strange moment, this is
  a likely cause.
- **`ddl-auto=validate`** means the app will not start if an entity disagrees with the
  schema. That is intentional. Fix the entity — do not change the migration.

---

## 8. Suggested order and dependencies

```
Slice 1 (done) ──> Slice 2 ──> Slice 3 ──> Slice 4
                                   └──────> Slice 5 (enrollment half)
Slice 5 (mentor half) — mostly done; only the accreditation screen is left
```

- **Slice 2** needs applications to exist → run the app as `ana` and submit a few.
- **Slice 3** needs Slice 2 to move things to `UNDER_ACADEMIC_REVIEW` (or force the status
  as `admin` while developing).
- **Slice 4** needs Slice 3's preliminary lists.
- **Slice 5's accreditation screen** has no dependencies — the smallest useful thing on the
  board, and a good place to start if others are still setting up.

**If you are blocked on another slice,** don't wait. Log in as `admin` and use **force
status** to push an application into the state you need, or put the row in by hand:
`docker exec -it phd-db psql -U phd -d phd`.

## 9. Where to ask

- **Regulation unclear?** → add it to `open-regulatory-questions.md`, ask the professor.
- **Which statuses can follow which?** → `transition-map.md`.
- **Why is this rule in the database rather than in Java?** →
  `guard-bypass-in-magisterski.md`.
- **Is this already built?** → `spec-coverage.md`, checked line by line against the spec.
- **What is the state of the project?** → `onboarding.md`.
- **How do I run any of this?** → `../../STEP-BY-STEP.md`.

---

## 10. The whole board at a glance

### How the slices chain together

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
    │  (Slice 1 screen,                   │                    │                 │
    │   Slice 4 entity)                   │            council decides — FINAL   │
    │                                     │                    │                 │
    │                                     │       FINAL_ACCEPTED / FINAL_REJECTED│
    │                                     │                    │                 │
    │                                     │                    └──> mentor final │
    │                                     │                         consent      │
    │                                     │                              │       │
    └─────────────────────────────────────────────────────────────> ENROLLED ◄───┘
                                                             (contract + 3 signatures)
```

Running alongside all of it, with no status of its own:

```
  Координатор ──> create конкурс, add programmes, set slots, set required documents,
                  accredit mentors ──> everything above depends on this existing
  Ментор      ──> initial consent (at application) and final consent (before enrollment)
  SYSTEM_ADMIN ─> force any status, for demos and when you are blocked
```

### Each slice in full

The same five slices as §5, written as a complete inventory: what the slice *is*, what it
receives and hands on, every entity you have to write, every screen, and roughly how big it
is. **The tables all exist already** — every entity below is a Java class mapped onto a
table that Flyway has already created. You are never designing schema, you are mapping it.

Sizes are relative to each other, assuming you have done §1–§7 already.

---

#### Slice 1 — Candidate portal · ✅ essentially done

**What it is.** Everything a кандидат does alone: make an account, fill in an application,
attach the paperwork, and submit it. It is the only slice a member of the public ever
touches, and it is the worked example for every other slice.

**Receives:** a published конкурс (created by the coordinator).
**Hands on:** applications in `SUBMITTED` → Slice 2.

**Entities:** none left. `Candidate`, `Application`, `PriorEducation`,
`ApplicationDocument`, `DocumentType`, `CallStudyProgramRequiredDocument` all exist.

**Left to build:** the **appeal-filing screen** only — a кандидат whose outcome was
`PRELIMINARY_REJECTED` or `INELIGIBLE` writes an образложение, attaches evidence, and files.
It writes the `Appeal` entity, **which Slice 4 also needs** — agree with that person who
creates the class, then one of you just uses it.

**Size:** small. One form, one entity shared with Slice 4.

---

#### Slice 2 — Administrative review

**What it is.** The paperwork gate. Someone in the служба opens a submitted application and
answers one question: *is the documentation complete?* If yes it goes to the academics; if
no it is rejected with a structured reason. No academic judgement happens here at all — this
slice never looks at grades.

**Receives:** `SUBMITTED` (from Slice 1).
**Hands on:** `UNDER_ACADEMIC_REVIEW` → Slice 3. Or terminates the application at
`INELIGIBLE` with reason `INCOMPLETE_DOCUMENTS`.

**Entities to write:** **none.** This is the pleasant surprise of this slice — Slice 1's
upload feature already built `ApplicationDocument`, `DocumentType` and
`CallStudyProgramRequiredDocument`, *and* the required-vs-attached comparison lives in
`CandidateApplicationServiceImpl` (it drives the candidate's checklist and
`MissingDocumentsException`). Reuse it.

**Screens:**
1. **Queue** — applications with status `SUBMITTED`: шифра, programme, submission date,
   newest first, each linking to the detail.
2. **Detail** — the candidate's data, prior education, and the document list with each
   required item marked present or missing. Two buttons: *Премини на академска проверка* and
   *Одбиј — некомплетна документација* (which must collect a reason).

**Service:** `AdministrativeReviewService`, two methods, each a thin call to
`ApplicationTransitionService`. Almost no logic of your own.

**The database already guarantees:** only your three moves are legal for `ADMIN_OFFICE`; a
move to `INELIGIBLE` without a reason code is refused; both steps are audited with your
username.

**Size:** **smallest of the remaining slices.** Two read-only-ish screens and two
transitions. Good first slice for whoever is least comfortable.

---

#### Slice 3 — Academic review, eligibility, ranking · *the biggest*

**What it is.** Where the Правилник actually decides someone's future. For each candidate:
are conditions U1–U5 met? Then rank everyone who qualifies, and publish two anonymised
lists. This is the intellectual core of the whole system.

**Receives:** `UNDER_ACADEMIC_REVIEW` (from Slice 2).
**Hands on:** published preliminary lists and `PRELIMINARY_ACCEPTED` /
`PRELIMINARY_REJECTED` → Slice 4.

**Entities to write** — both map V7:

- **`AdmissionList`** → `admission_list`. Fields: `callStudyProgram`, `listType`
  (`PRELIMINARY_ADMITTED` / `PRELIMINARY_REJECTED` / `FINAL`), `published`, `publishedAt`,
  `publishedBy`, `createdAt`. Note the CHECK: `published = true` **requires** both
  `publishedAt` and `publishedBy` — set all three together or the insert fails.
- **`AdmissionListEntry`** → `admission_list_entry`. Fields: `admissionList`,
  `application`, `rank`, `note`.

**Do not re-implement the rules.** `EligibilityService` already runs U1–U5:

```java
var evaluation = eligibilityService.evaluateAndRecord(
        applicationId, EnglishProofStatus.PROVEN, HumanDecision.APPROVED,
        HumanDecision.APPROVED, currentUser.requireUsername());
```

**Screens:**
1. **Review queue** — applications in `UNDER_ACADEMIC_REVIEW`.
2. **Eligibility screen** — the heart of it. Show the computed facts (total ECTS, the
   **worst** per-cycle просек, English proven or not) with U1–U3 already decided. Then two
   radio groups for the human decisions the system cannot make: **U4** соодветност на
   претходните студии, and **U5** additional conditions. On save the overall outcome
   appears.
3. **Ranking** — eligible candidates for one programme, a rank number per row.
4. **Preliminary lists** — build both lists, preview, then **publish. Publishing is
   one-way.** Warn before the button.

**Services:** `RankingService`, `AdmissionListService` (build / preview / publish).

**The database already guarantees:** you cannot mark someone `ELIGIBLE` while a condition
is unmet or pending; `ELIGIBLE_WITH_EXCEPTION` is possible only on U2 and only where that
programme grants the Art. 21 7.50 exception; **a published list and its rows are immutable**
(Art. 29(3), enforced by trigger, with an audited admin override); you cannot accept beyond
programme places or mentor capacity.

**Size:** **the largest slice.** Four screens, two entities, two services, and the only
place where the U1–U5 model is user-visible. Give it to whoever has the most time.

---

#### Slice 4 — Appeals and the final list

**What it is.** Due process. A rejected candidate contests the decision, the совет rules on
it **once and irreversibly**, and then the Стручен совет confirms the final list for the
whole University. Every action here is a legal act under Art. 28–29.

**Receives:** `PRELIMINARY_*` outcomes (from Slice 3).
**Hands on:** `FINAL_ACCEPTED` → Slice 5's enrollment half.

**Entities to write** — both map V8:

- **`Appeal`** → `appeal`. Fields: `application`, `appealTypeCode`, `preliminaryStatus`,
  `rationale` (**required** — образложение), `submittedAt`, `decision`
  (`ACCEPTED` / `PARTIALLY_ACCEPTED` / `REJECTED`), `decisionRationale`, `decidedBy`,
  `decidedAt`. Two CHECKs to know about: `preliminaryStatus` may only be
  `PRELIMINARY_REJECTED` or `INELIGIBLE`, and if `decision` is set then `decidedBy` and
  `decidedAt` must be too.
- **`AppealDocument`** → `appeal_document`. Fields: `appeal`, `fileName`, `contentType`
  (FK to `allowed_document_format`), `storageRef`, `uploadedAt`.

**Coordinate with Slice 1** — the filing screen there writes the same `Appeal` class.

**Screens:**
1. **Appeal inbox** (council) — appeals awaiting a decision, with rationale and evidence.
2. **Decide** — accept / partially accept / reject, with a written rationale.
   **Warn before saving: this cannot be undone** (Art. 28(3), enforced by trigger).
3. **Board screen** — preliminary lists per programme, *Утврди конечна листа*, publish.

**Services:** `AppealService` (decide), `FinalListService` (confirm + publish). The final
list reuses `AdmissionList` with `listType = 'FINAL'`.

**The database already guarantees:** an appeal can only be filed for an application in
`APPEAL_SUBMITTED`; a recorded decision cannot be changed or cleared; only
`DOCTORAL_BOARD` may author a `FINAL_*` status; published lists show only the шифра.

**Size:** medium-large. Three screens, two entities, two actors, and the trickiest UX
question in the project — making irreversibility obvious before someone clicks.

---

#### Slice 5 — Mentors, enrollment and the study contract

**What it is.** Two halves that share an actor. **Half A:** who may supervise, and how many
students each can take. **Half B:** turning an accepted candidate into an enrolled doctoral
student with a signed contract and a dossier — the last step in the whole system.

**Receives:** nothing for Half A (start immediately); `FINAL_ACCEPTED` for Half B.
**Hands on:** `ENROLLED` and a row in `doctoral_student_full`. End of the line.

**Half A — mentors · partly built.** `Mentor`, `CallStudyProgramMentor`, `MentorConsent`
and `MentorService` all exist, and `web/mentor/` lets a mentor grant Art. 31 consent.
**What is missing is the coordinator's side:** a screen to add/remove accredited mentors on
a конкурс, set slots per mentor, and show how many are used. The table and the capacity
trigger are there; nothing in the UI writes them. Also unenforced: the spec's requirement
that the mentor list be *утврдена пред објавување* — settled before the конкурс is
published.

**Half B — enrollment.** Entities to write, all mapping V6:

- **`StudyContract`** → `study_contract`. Fields: `application`, `contractNumber`,
  `generatedAt`, `note`.
- **`StudyContractSignature`** → `study_contract_signature`. Fields: `studyContract`,
  `signatoryRole` (**студент / раководител / декан**), `signedBy`, `signedAt`. Composite
  key on contract + role.
- **`DoctoralStudent`** → `doctoral_student`. Fields: `application`,
  `matriculationNumber` (матичен број, unique), `academicStatus`, `enrolledAt`.

**Screens:** mentor list per конкурс (Half A); enrollment confirmation, contract
generation, signature collection, dossier (Half B).

**Service:** extend `MentorService`; add `EnrollmentService`.

**The database already guarantees:** acceptance is blocked past mentor capacity or
programme places; a contract can only be generated for a `FINAL_ACCEPTED` application
(Art. 32); **enrollment requires all three signatures** — the trigger counts them and
refuses at fewer than 3 (Art. 32(2)); a dossier only opens for an `ENROLLED` application;
matriculation numbers are unique.

**Size:** medium for Half A's one screen; medium-large for Half B's three entities and
signature flow. Splittable between two people along the A/B line.

---

#### Not owned by any slice — the coordinator's setup, and one migration

These block or degrade everyone else, and nobody has claimed them:

| What | Why it matters | Where |
|---|---|---|
| Screen to configure the **required-document list** per конкурс | Currently only `DevDataSeeder` sets it, so a real конкурс cannot define its own paperwork. The coordinator picks from the eight fixed types; `OTHER` is the escape hatch for *"други документи утврдени во конкурсот"*. Creating new types is deliberately not allowed | `web/call/` |
| Drive конкурс statuses **`ACTIVE → CLOSED → ARCHIVED`** | Only `DRAFT → PUBLISHED` has a screen; the rest of the lifecycle cannot be driven from the UI at all | `web/call/` |
| **Art. 20(5) fields not yet modelled** — организатор/единица, критериуми за селекција, други елементи | The Правилник requires the конкурс to state them; our `call` table has no columns for them | one migration, **V15+** |
| Friendly message for a **disallowed document format** | The FK rejects it, but the user sees a raw database error | `web/candidate/` |

**Start here if you want the highest value for the least work** — `spec-coverage.md` ranks
the coordinator screens first precisely because they unblock realistic setup for all four
other slices.

### Blocked? Don't wait.

Log in as `admin` and **force the status** you need, or edit the row directly with
`docker exec -it phd-db psql -U phd -d phd`. Nobody should ever sit idle waiting for
another slice to land.
