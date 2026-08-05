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
- Open a pull request on GitHub, ask one of us to review, then merge.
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
- Every schema change is a **new file**: `V10__something.sql`, `V11__…`. **Never edit a
  migration that has already been applied** — Flyway checksums them and will refuse to
  start.
- **Claim your number in the group chat** before you write it, so two people don't both
  create `V10`.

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
| Database, V1–V9 | `src/main/resources/db/migration/` | The whole admissions lifecycle, every rule enforced |
| Eligibility rules U1–U5 | `eligibility/` | Pure Java, no database. Give it prior education + thresholds, get an outcome |
| `EligibilityService` | `service/` | Runs those rules for an application and saves the result |
| `ApplicationTransitionService` | `service/` | The **only** legal way to change status |
| Login + roles | `config/SecurityConfig` | Form login, five roles, `CurrentUser` gives you who is signed in |
| Entities + repositories | `model/`, `repository/` | StudyProgram, Call, CallStudyProgram, Candidate, Application, PriorEducation, ApplicationConditionResult, AppUser |
| Layout, theme, i18n | `templates/fragments.html`, `static/css/app.css` | FINKI colours, nav, MK/EN switch |
| Demo data | `config/DevDataSeeder` | Two programmes, an open конкурс, one account per role |

Each slice adds the entities for **its own** tables — listed per slice below.

---

## 5. The five slices

Roughly equal in size. Slice 1 is **already built** — it is your reference.

### ✅ Slice 1 — Candidate portal *(done; read it as the example)*

Actor: **Кандидат**. Built: list my applications, create a draft, add prior education,
submit. Still to do inside this slice, if someone wants it: **document upload** (the
`application_document` table exists, V5), and **filing an appeal** (V8, coordinate with
Slice 4).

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
1. `ApplicationDocument` entity + repository (table `application_document`, V5).
2. A read query for "documents required by this конкурс vs documents attached" — the
   required list is `call_study_program_required_document`.
3. `AdministrativeReviewService` — two methods, each calling `ApplicationTransitionService`.
4. Controller in `web/review/`, templates in `templates/review/`.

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
1. `Mentor`, `CallStudyProgramMentor`, `MentorConsent` entities (V3).
2. `MentorService` (accreditation + slots + consent).
3. `StudyContract`, `StudyContractSignature`, `DoctoralStudent` entities (V6).
4. `EnrollmentService`; controllers in `web/mentor/` and `web/enrollment/`.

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
Slice 5 (mentor half) — can start immediately, no dependencies
```

- **Slice 2** needs applications to exist → run the app as `ana` and submit a few.
- **Slice 3** needs Slice 2 to move things to `UNDER_ACADEMIC_REVIEW` (or set the status
  manually in the database while developing).
- **Slice 4** needs Slice 3's preliminary lists.
- **Slice 5's mentor half** has no dependencies — a good place to start if others are still
  setting up.

**If you are blocked on another slice,** don't wait: put the row in the database by hand
(`psql`) to get the state you need, and carry on.

## 9. Where to ask

- **Regulation unclear?** → add it to `open-regulatory-questions.md`, ask the professor.
- **Which statuses can follow which?** → `transition-map.md`.
- **Why is this rule in the database rather than in Java?** →
  `guard-bypass-in-magisterski.md`.
- **What is the state of the project?** → `onboarding.md`.
