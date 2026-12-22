# Step by step — from a fresh clone to your first merged slice

**This is the "what do I type" file.** Follow it top to bottom the first time; after that
you'll only need §7 onward.

It is deliberately *not* a description of the project. For those, read:

| You want | Read |
|---|---|
| What the project is | [`docs/notes/onboarding.md`](notes/onboarding.md) |
| **What is built, and what is left** | [`TASKS.md`](TASKS.md) |
| The rules every change follows, and the glossary | [`notes/conventions.md`](notes/conventions.md) |

By the end of §6 you will have the app running with demo data and will have clicked
through a complete candidate application. That takes about 30 minutes, most of it
downloads.

---

## 1. Install the three things you need

| | Why |
|---|---|
| **Java 17** — exactly 17 | The build refuses anything else |
| **Docker Desktop** | The tests boot a real PostgreSQL 17; the app needs a database |
| **Git** | — |

Optional: `poppler` (`brew install poppler`, or `apt install poppler-utils`) — only if you
want to read the PDFs in `docs/sources/` yourself. They are the legal source of truth, and they are
scanned text, so you need `pdftotext` to search them.

Check what you have:

```sh
java -version      # want 17.x
docker ps          # want a table, not "Cannot connect to the Docker daemon"
```

If `docker ps` errors, Docker Desktop isn't running. Start it and wait for the whale icon
to settle before continuing — half the confusing failures below are just Docker not up yet.

## 2. Clone it

```sh
git clone https://github.com/MartinJanev/phd-studies-platform.git
cd phd-studies-platform
git checkout develop   # current work; main holds the last release
```

## 3. Point the build at Java 17

Your machine's default JDK is probably newer. This must be set in **every terminal** you
build from, so consider putting it in your shell profile.

```sh
# macOS
export JAVA_HOME="$(/usr/libexec/java_home -v 17)"

# Linux — adjust to your install, or use sdkman: sdk use java 17.0.x-tem
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk

# Windows PowerShell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17"
```

Verify it took:

```sh
./mvnw -version    # "Java version: 17.x" — on Windows use mvnw.cmd, or ./mvnw in Git Bash
```

You do **not** need to install Maven. The wrapper (`./mvnw`) is committed and downloads
the right version itself, so the first command you run will be slow.

## 4. Prove your setup works — the fast tests

These are the pure eligibility rules (U1–U5). No Spring, no database, no Docker. They run
in well under a second.

```sh
./mvnw -Dtest=EligibilityEvaluatorTest test
```

Green? Java is set up correctly. If not, it's almost always `JAVA_HOME` — go back to §3.

## 5. Start a database

The app's defaults in `src/main/resources/application.properties` expect a database called
`phd`, user `phd`, password `phd`, on the standard port **5432**. `compose.yaml` in the
project root creates exactly that, so you won't have to pass any overrides. From the project
root:

```sh
docker compose up -d
docker compose ps       # want phd-db "healthy" and phd-mail "running"
```

This starts two containers: **`phd-db`** (PostgreSQL 17) and **`phd-mail`** (Mailpit, which
catches the app's e-mails; see §6). The database keeps its data in a Docker volume
(`phd-db-data`), so stopping or restarting it loses nothing. Both come back on their own when
Docker Desktop starts.

**If port 5432 is already taken** (you have another Postgres), copy `.env.example` to `.env`
if you haven't yet, and set a different port in it:

```sh
PHD_DB_PORT=5544
```

Then run `docker compose up -d` again. Compose maps the database to that port, and the app
reads the same setting from `.env`, so the run command in §6 doesn't change.

Useful later:

```sh
docker compose stop      # stop both; your data is still there
docker compose up -d     # start them again
docker compose down -v   # throw the database away and start clean (-v deletes the volume)
```

**Upgrading from a database you started with `docker run`?** Its container is also named
`phd-db`, so Compose can't create its own until the old one is gone. Remove the old
containers once (this deletes their data; the dev profile seeds it again):
`docker rm -f phd-db phd-mail`, then `docker compose up -d`.

## 6. Run the app

```sh
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

The `dev` profile is what seeds the demo data — without it the database is empty, every
screen is behind a login, and there are no accounts, so you cannot get in.

Flyway builds the whole schema on startup — every file in `src/main/resources/db/migration/`.
Watch for `Successfully applied N migrations` the first time.

Open **http://localhost:8080**.

### The demo accounts

Every one uses the password **`lozinka`**:

| Username | Role | What they can do |
|---|---|---|
| `ana` | Кандидат | Apply, add prior education, upload documents, submit |
| `sluzba` | Административна служба | Check document completeness, send on or reject |
| `koordinator` | Координатор | Create and publish конкурси (publishing needs the Стручен совет's confirmed mentor lists and an English version of every text, V47/V50); read the annual doctoral reports (`/reports`); run the Art. 42 seminars and conferences (`/activities`) |
| `sovet` | Совет на студиската програма | Eligibility, ranking, прелиминарни листи, приговори, review of subjects from another programme; the final decision on annual doctoral reports (`/reports`) |
| `strucen` | Стручен совет за докторски студии | Confirm each programme's mentor list before a конкурс is published; confirm and publish the конечна листа |
| `dekan` | Декан | Sign the договор за студирање as the dean (Art. 32(2)) |
| `mentor` | Ментор | Grant Art. 31 consent; pick and sign an accepted candidate's subjects; review assigned doctoral students' annual reports |
| `mentor2`, `mentor3` | Ментор | Two more accredited mentors (Гушев, Здравкова), for three-member commissions (Art. 42(2)) |
| `student` | Докторанд (logs in as Кандидат) | Марко, already enrolled under `mentor`: the Art. 42 seminars and conferences (`/my/activities`) |
| `admin` | Систем администратор | Switch into any role, force a status, edit/delete |

`admin` is the one to use while developing: it can switch roles from the nav bar, so you
don't have to log out and back in to see another actor's view.

The interface is Macedonian by default. Add `?lang=en` to any URL for English, `?lang=mk`
to switch back.

### Click through this before writing any code

**This is Slice 1, and it is the worked example you will copy.** Fifteen minutes here
saves you an afternoon later.

1. Log in as `ana`.
2. **Мои пријави** → create a draft application. Pick a study programme.
3. Add a **prior education** row — one per completed cycle. Note that the просек (GPA) is
   per cycle, not one combined number. That is Art. 21 and it matters; see
   [`notes/conventions.md`](notes/conventions.md) §3.
4. **Propose a mentor.** Only mentors accredited for that конкурс appear.
5. **Upload a document.** The checklist shows what this конкурс requires and what is still
   missing.
6. **Submit.** If a required document is missing, the submit is refused and the message
   names which one — that refusal comes from the *database*, not from the form.
7. Log out, log in as `mentor`, and grant consent for the candidate who just proposed you.

Then read the code you just used, in this order — about 20 minutes:

```
src/main/java/mk/ukim/finki/phd/web/admission/candidate/CandidateApplicationController.java
src/main/java/mk/ukim/finki/phd/service/admission/impl/CandidateApplicationServiceImpl.java
src/main/resources/templates/candidate/application-detail.html
```

### Click through seminars and conferences (slice 8)

Art. 42 gives every doctoral student two seminars and three annual conferences. This walks one
conference from application to the day it is held, then starts a seminar. It needs fresh demo
data, and two browsers (or one private window) save you logging in and out.

**The conference, КОНФ-1.** It starts open, and Марко (`student`) has already applied.

1. As `koordinator`: **Конференции → Управување со настани**, open КОНФ-1, then **Пријави**. Марко's
   application has no documents, so return it with a reason.
2. As `student`: the home page shows the open deadline. Open the application, read the reason, upload
   an О11-ГК (any PDF) and submit again.
3. As `koordinator`: on the event's page choose **Затвори пријавувањето**. **Список О12** appears. Open
   it: it is empty and warns that one application is not checked yet.
4. Go to **Пријави** and accept it. It joins the agenda. О12 now lists Марко, and **Печати** prints only
   the form. The faculty sends it to the школа за докторски студии outside the system.
5. The школа answers with a date and a representative. **Закажи** with a date **three days** from now,
   then try **Објави**. It is refused: Art. 42(4) wants the agenda out at least 7 days before.
6. Publish again with a new date, **nine days** from now. This time it goes through.
7. Log out and open `/conferences`. The agenda is public: date, venue, speaker and title.
8. As `koordinator`, open Марко's **Комисија** from **Пријави**. Add `mentor`, `koordinator` and
   the school representative selected when scheduling (`strucen`). Choose **Формирај ја комисијата**.
9. Once the scheduled time arrives, a member can open **Сесии на конференции** and record Марко's
   outcome. Until then the session is read-only. The demo can continue with the seminar below.
10. Once every candidate has an outcome, `koordinator` can mark the conference **Одржан**.
    Each member signs the minutes from their own account. The third signature finalises the
    result for Марко. Archiving requires signed minutes for every candidate.

**The seminar, СЕМ-1.** It starts as a draft.

1. As `koordinator`: open СЕМ-1 and choose **Отвори за пријавување** with a future deadline. The event's
   page now lists the e-mails to the programme's students and their mentors.
2. As `student`: under **Конференции**, open your seminars and conferences and apply for СЕМ-1. Enter 5
   pages and submit. It is refused: the paper must be **over** 5 pages (Art. 42(2)). Enter 6 and submit.
3. As `koordinator`: accept it under **Пријави**.
4. As `mentor`, open **Комисии**, propose a commission with `mentor`, `mentor2` and `mentor3`,
   then sign in as `sovet` to approve it. The paper enters review. The review itself is
   tracked under A42.4 in [`TASKS.md`](TASKS.md).

### Click through the student file (payments, grades, reminders)

The служба keeps a student's payments and course results; the student reads them back and is
reminded of what is still open.

1. As `student` (Марко): the homepage card under his programme says **Школарина за 1. семестар**,
   with no confirmed payment yet. **Запишување → Мои студии** shows his courses and every seminar
   and conference with the ECTS earned so far; **Запишување → Уплати** is still empty.
2. As `sluzba`: **Запишување → Студентски досиеја**, open Марко, then **Евидентирај потврдена
   уплата**. Choose *Школарина за семестар*, semester 1, an amount, today's date and the number of
   the уплатница.
3. As `student` again: the payment is listed and the reminder is gone.

Course results go on the same page, under **Предмети и оценки**, for a student whose subjects
were signed by the mentor (slice 6). A course that was not completed is enrolled again from
there in a later semester; until then the student's homepage reminds them of it.

### E-mail (optional)

The app sends its e-mails itself, but it hands each one to an **SMTP mail server**, which
delivers it to the inbox. Until a mail server is configured, the default
`phd.mail.transport=log` only writes one log line per mail (masked address and subject,
never the body) instead of sending it. So you need nothing extra to run the app, and a
test copy with demo data can never e-mail a real person.

To see the mails the app sends, use **Mailpit**. It is a mail server for development: it
catches everything and shows it in a browser, and nothing reaches a real inbox. `docker
compose up -d` (§5) already started it as `phd-mail`; run the app with the `mailpit` profile:

```sh
./mvnw spring-boot:run "-Dspring-boot.run.profiles=dev,mailpit"   # quoted: PowerShell splits it otherwise
```

Open **http://localhost:8025** to read the mails. The settings are in
`src/main/resources/application-mailpit.properties`.

To get them in a real inbox, use the `gmail` profile instead of `mailpit`. It sends through your
own Gmail, and every mail goes to you, whoever it is for (the subject names the recipient).
How to set it up is at the top of `src/main/resources/application-gmail.properties`. Production needs FINKI's SMTP relay and
sender address instead (open question E6 in
[`notes/seminars-conferences-tasks.md`](notes/seminars-conferences-tasks.md)).

Mails are not sent at the moment something happens. They wait in the `notification_outbox`
table, and a background job sends the due ones every 30 seconds and retries those that fail
(`phd.mail.dispatch.*` in `application.properties`). To see what happened to a mail, look at
its `status`, `attempts` and `last_error` there.

Each mail is a page in `src/main/resources/templates/mail/`: its `<title>` is the subject, and the
words are `mail.*` keys in the three `messages*` bundles. To add one, add the template, the keys,
a method in a factory such as `ActivityNotifications`, and a case in `ThymeleafMailRendererTest`.
`phd.mail.disabled-templates` stops a template from being mailed. Two steps
send mail today: opening a seminar or conference for applications (to the programme's students and
their mentors) and returning an application (to its student). The event's page lists how each was
delivered. The demo data opens its КОНФ-1 directly, so it starts with no mails.

## 7. Run the whole test suite

Now that Docker is up, run everything. This boots a throwaway PostgreSQL 17 via
Testcontainers, applies every migration, and checks the JPA entities against the result.

```sh
./mvnw test
```

Expect a couple of minutes on the first run. **Do this before every push.**

---

# Building your slice

## 8. Pick one

Go to [`TASKS.md`](TASKS.md), pick an open task, and claim it in the group chat. Slice 1 —
the candidate portal — is the reference for how a screen is built.

## 9. Branch

```sh
git checkout develop
git pull
git checkout -b feature/TX.4-status-timeline
```

**Never commit to `main`.** Work branches off `develop` and merges
back into it; that branch goes to `main` as a whole when slice 8 is done. One branch per task. Put the task ID from `TASKS.md` in the
branch name and the PR title, so the review and the task line up without anyone explaining
which is which.

## 10. Build it — the six files, in this order

A slice is one feature cut through every layer. Work bottom-up; each step compiles before
you start the next.

| # | What | Where | Copy from |
|---|---|---|---|
| 1 | Entity | `model/<section>/Thing.java` | `model/admission/ApplicationDocument.java` |
| 2 | Repository | `repository/<section>/ThingRepository.java` | `repository/admission/ApplicationDocumentRepository.java` |
| 3 | Service interface | `service/<section>/ThingService.java` | `service/admission/CandidateApplicationService.java` |
| 4 | Implementation | `service/<section>/impl/ThingServiceImpl.java` | `service/admission/impl/CandidateApplicationServiceImpl.java` |
| 5 | Controller | `web/<section>/<area>/ThingController.java` | `web/admission/candidate/CandidateApplicationController.java` |
| 6 | Template | `templates/<area>/screen.html` | `templates/candidate/application-detail.html` |

**Copy the shape from the file in the last column — don't retype it from memory.** The
skeletons below are what each one looks like; the real files have the details.

**1. Entity** — mirror the table exactly. You are never designing schema; every table
already exists and Flyway has already created it.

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

**2. Repository**

```java
public interface ApplicationDocumentRepository extends JpaRepository<ApplicationDocument, Long> {
    List<ApplicationDocument> findByApplicationId(Long applicationId);
}
```

**3–4. Service** — interface in `service/<section>/`, implementation in `service/<section>/impl/`.

```java
@Service
public class AdministrativeReviewServiceImpl implements AdministrativeReviewService {

    @Override
    @Transactional
    public void passToAcademicReview(Long applicationId, ActorRole role, String actorUser) {
        transitions.transition(applicationId, ApplicationStatus.UNDER_ACADEMIC_REVIEW,
                               role, actorUser);
    }
}
```

**5. Controller** — GET returns a view name, POST does the work and redirects.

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
            service.passToAcademicReview(id, currentUser.role().orElseThrow(),
                                         currentUser.requireUsername());
        } catch (TransitionNotAllowedException e) {
            redirect.addFlashAttribute("errorKey", "review.error.transition");
        }
        return "redirect:/review/queue";
    }
}
```

**Always take the acting user and role from `CurrentUser`, never from a form field** —
otherwise someone could claim to be another person, and the audit trail would lie.

**6. Template** — copy an existing one for the layout.

```html
<!DOCTYPE html>
<html xmlns:th="http://www.thymeleaf.org" lang="mk">
<head th:replace="~{fragments :: head}"></head>
<body>
<nav th:replace="~{fragments :: nav}"></nav>
<main class="container">
    <h1 th:text="#{review.queue.heading}">Queue</h1>
    <p class="error" th:if="${errorKey}" th:text="#{${errorKey}}"></p>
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

Cyrillic text *inside* a `th:text` tag is design-time placeholder — it never reaches a user,
and it is fine. Cyrillic in a Java string is not.

**Own your folder.** Your controllers go in `web/<yourarea>/`, your templates in
`templates/<yourarea>/`. The files everyone collides on are `fragments.html`, `app.css`,
`messages*.properties` and `SecurityConfig.java` — keep edits there small and say so in the
group chat.

After each step:

```sh
./mvnw -q test-compile
```

If an entity disagrees with the database by so much as a column type, the app refuses to
start. That is intentional — fix the entity, **never** edit an applied migration.

### If you need a new table

New schema goes in a **new** migration file — never edit one that has been applied, because
Flyway checksums them and will refuse to start.

```
src/main/resources/db/migration/V<n>__what_it_does.sql
```

**The next free number is one past the highest in `ls src/main/resources/db/migration/`.**
(V13 does not exist and never did — it was skipped while numbering. Nothing is missing.)
**Claim your number in the group chat** before you write it, so two people don't both take it.

Every migration cites the article of the Правилник it enforces, in a comment at the top.
Copy that habit from any existing file.

**Every constraint and trigger you add needs a test that names it, or the build fails.**
`SqlScriptTest` compares the schema with the test sources: a CHECK, UNIQUE, FOREIGN KEY or
trigger that no test mentions by name is refused. The quickest way to write one:

```
src/test/resources/db/V<n>_<what>_tests.sql     ← picked up and run automatically
```

Copy the `expect_reject` / `expect_accept` helpers from any existing `V*_tests.sql`. Each check
prints a `PASS` or `FAIL` row, and the build fails on any `FAIL`. **Name the constraint in the
check's label** (`'bad shape rejected (call_deadline_order_ck)'`) — a rejection proves only that
the database said no; naming the constraint is how a reader knows the *right* rule said it.
Seed far-future dates (2098): a deadline compared with `now()` turns a passing test into a
failing one the day it expires.

`src/test/resources/db/untested-constraints.txt` lists the constraints that predate this rule.
It may only shrink — if your test names one of them, delete its line in the same PR.

### Getting the state you need

Need an application at a status deep in the flow? Don't click through it. Log in as `admin`, use
**force status** to push an application into the state you need, and carry on. Failing
that, edit the row directly:

```sh
docker exec -it phd-db psql -U phd -d phd
```

## 11. Test it

Two kinds, and you need both:

```sh
# the screen — fast, no database. Copy: src/test/java/.../web/common/StudyProgramControllerTest.java
# the rules  — real Postgres.    Copy: src/test/java/.../service/admission/CandidateApplicationServiceTest.java
./mvnw test
```

**Test the rejections, not just the happy path.** An untested rejection path is a defect
here — rejections are the thing that gets audited, and they are legal acts.

## 12. Check yourself before you push

- [ ] `./mvnw test` is green
- [ ] No user-visible string is hardcoded — every one is a key present in **all three** of
      `messages.properties`, `messages_en.properties`, `messages_mk.properties`
- [ ] No status is changed with `save()` — every one goes through
      `ApplicationTransitionService`
- [ ] No role is hardcoded — it comes from `CurrentUser`. (The only two exceptions:
      `CANDIDATE` acting on their own application, and `SYSTEM_ADMIN`. Some transitions are deliberately
      granted to two roles, which is why this matters more than it looks.)
- [ ] Your task's box is ticked in `TASKS.md`, in this same PR
- [ ] No legal number is hardcoded — GPA 8.00/7.50, ECTS 300/360 and every deadline are
      configured per Call or per StudyProgram
- [ ] Nothing invented. If the Правилник was unclear, the question went into
      `open-regulatory-questions.md` rather than into your code as a guess

## 13. Open the PR

```sh
git push -u origin feature/TX.4-status-timeline
gh pr create --base develop --fill      # or open it on github.com
```

**Reviewers are requested automatically** from `.github/CODEOWNERS` (@MartinJanev,
@vanesapoposka, @evgenijagrujevska); get a colleague's review before merging.

Keep it under ~30 changed files — bigger than that and it doesn't get read properly. Write
commit messages that say *why*; the history is this project's memory.

---

## When it goes wrong

**`Could not find a valid Docker environment`** — usually not a Docker problem. If Docker
Desktop *is* running, it's version skew between Docker Engine and Testcontainers; we pin
`testcontainers.version` to 1.21.4 in `pom.xml` to fix it. If a future engine breaks it
again, bump that property.

**The app won't start: `Schema-validation: missing column ...`** — an entity and the schema
disagree. Fix the **entity**. Do not edit the migration.

**`Migration checksum mismatch`** — someone edited a migration that had already run. Restore
the file to what it was and put the change in a new `V15__…` instead. To recover locally:
`docker compose down -v` and go back to §5.

**Port 8080 already in use** — another copy of the app is still running.
`./mvnw spring-boot:run -Dspring-boot.run.arguments="--server.port=8081"`.

**A test that expects a failure passes, but for the wrong reason** — this has bitten us. Two
of our tests once expected a rejection and got one, just not the rejection they meant (the
`@Transactional` bug below was the cause). If an assertion of rejection goes green, check
*which* rejection you got.

**Your change to a service silently isn't in a transaction** — you probably called one
public method of a service from another public method of the *same* service. Spring's proxy
doesn't intercept that, so the transaction never happens. Move the shared code into a
`private` method and call that. *(This cost us an afternoon; it made the transition guard
reject everything.)*

**A constraint fires at a strange moment, mid-operation** — Hibernate flushes before native
queries, which can push a half-updated row into the database and trip a constraint before
you meant to write it. That is the usual cause.
