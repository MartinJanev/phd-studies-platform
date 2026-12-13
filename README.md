# Докторски студии — систем за запишување (FINKI, UKIM)

System for third-cycle (doctoral) studies at FINKI, UKIM. Admissions run end to end: from
opening a конкурс through preliminary lists, appeals, the final list and enrollment, to the
mentor-signed subject list and annual progress reports (slices 0–7). **Next is slice 8,
Art. 42: doctoral seminars and annual conferences.**

Spring Boot 3.3 · Java 17 · PostgreSQL 17 · Thymeleaf · Flyway

**Current work is on `develop`;** `main` holds the last release
(v2.3.0). Branch from, and open pull requests into, `develop`.

## Start here

| If you want to… | Read |
|---|---|
| **Get it running and ship your first slice** | [`docs/STEP-BY-STEP.md`](docs/STEP-BY-STEP.md) ← start here |
| What is built, and what is left | [`docs/TASKS.md`](docs/TASKS.md) |
| Find which file holds what | [`docs/notes/onboarding.md`](docs/notes/onboarding.md) |
| Know the conventions, glossary and invariants | [`docs/notes/conventions.md`](docs/notes/conventions.md) |
| Where the code still departs from the Правилник | [`docs/notes/regulations-audit.md`](docs/notes/regulations-audit.md) (tasks RC.1–RC.21) |
| Build slice 8 (Art. 42) | [`docs/notes/seminars-conferences-summary.md`](docs/notes/seminars-conferences-summary.md) |

## Prerequisites

- **Java 17** (the build refuses anything else)
- **Docker** — the tests boot a real PostgreSQL 17 via Testcontainers
- **poppler** (`brew install poppler` / `apt install poppler-utils`) — only if you need to
  read the PDFs in `docs/sources/`; they're the legal source of truth and are scanned text.

## Run it

```sh
# 1. Point the build at Java 17
export JAVA_HOME="$(/usr/libexec/java_home -v 17)"          # macOS
# export JAVA_HOME=/usr/lib/jvm/java-17-openjdk             # Linux
# $env:JAVA_HOME = "C:\...\jdk-17"                          # Windows PowerShell

# 2. A database matching the defaults in application.properties
docker run -d --name phd-db \
  -e POSTGRES_USER=phd -e POSTGRES_PASSWORD=phd -e POSTGRES_DB=phd \
  -p 5432:5432 postgres:17-alpine

# 3. The app, with demo data
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Then open **http://localhost:8080** — Flyway builds the schema on start.

Already using port 5432? Map `-p 5544:5432` instead and append
`-Dspring-boot.run.arguments="--spring.datasource.url=jdbc:postgresql://localhost:5544/phd"`.

The `dev` profile is what seeds the demo data. Without it there are no accounts, and every
screen is behind a login.

### Demo accounts (dev profile only)

All use the password **`lozinka`**:

| Username | Role |
|---|---|
| `ana` | Кандидат — apply, add prior education, upload documents, submit |
| `sluzba` | Административна служба |
| `koordinator` | Координатор — create and publish конкурси; read the annual doctoral progress reports |
| `sovet` | Совет на студиската програма — decides on annual doctoral progress reports, among its other decisions |
| `strucen` | Стручен совет за докторски студии |
| `dekan` | Декан — signs the договор за студирање (Art. 32(2)) |
| `mentor` | Ментор — see proposed candidates, grant Art. 31 consent, review annual reports for assigned doctoral students |
| `admin` | Систем администратор — switch into any role, force a status |

`admin` is the useful one while developing: it switches roles from the nav bar, so you
don't have to log out to see another actor's view.

Language switches with `?lang=en` / `?lang=mk` (Macedonian is the default).

## Test

```sh
./mvnw test                                    # everything (needs Docker)
./mvnw -Dtest=EligibilityEvaluatorTest test    # pure rules, ~0.05s, no Docker
```

## Layout

```
src/main/java/mk/ukim/finki/phd/
    eligibility/   pure U1–U5 rules — no Spring, no database
    subjects/      pure subject-selection rules for the mentor's signing
    model/         JPA entities, by section; enumerations/ and exceptions/ beside them
    repository/    Spring Data repositories, by section
    service/       operations, by section (+ impl/)
    web/           controllers, web/<section>/<area>/
    config/        security, i18n, dev seed data
                   sections: common, admission, enrollment, progress
                   (activities/ arrives with slice 8) — see docs/notes/onboarding.md §2
src/main/resources/
    db/migration/  Flyway — V1..V32 and V39 onward (no V13), each citing the article it enforces
    templates/     Thymeleaf
    messages*.properties   i18n (mk default, en)
docs/
    TASKS.md       project state: what is built, what is left, by slice
    STEP-BY-STEP.md    clone to running app, the build pattern, troubleshooting
    sources/       regulations.pdf, professor-spec.pdf, kni_doktorski_elaborat.pdf
                   — the source of truth (Macedonian)
    notes/         conventions, onboarding index, status machine, open regulatory
                   questions, the audit against the Правилник, the slice 8 notes
    notes/background/    settled reasoning, kept for the "why"
demo/              the course-demo briefing, runbook and SQL (see demo/README.md)
```

## The two rules that matter most

1. **The database enforces the regulations.** Deadlines, mentor capacity, anonymisation,
   list immutability and the legality of every status change are constraints and triggers,
   not just app code. Don't try to work around them — if the database says no, the
   Правилник says no. The converse does not hold yet: where the system still allows what
   the Правилник forbids is listed in `docs/notes/regulations-audit.md`.
2. **Never change an application's status with `save()`.** Always go through
   `ApplicationTransitionService`; it supplies the actor the audit trail requires and lets
   the database validate the move.

## Not in this repository

`reference/` (FINKI's `common-model` and `magisterski`) is gitignored. Everything verified
in them is recorded in `docs/notes/background/reference-conventions.md`, so you don't need
them to work here.
