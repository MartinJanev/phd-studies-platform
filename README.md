# Докторски студии — систем за запишување (FINKI, UKIM)

Admissions system for third-cycle (doctoral) studies at FINKI, UKIM: from opening a
конкурс through preliminary lists, appeals, the final list, and enrollment.

Spring Boot 3.3 · Java 17 · PostgreSQL 17 · Thymeleaf · Flyway

## Start here

| If you want to… | Read |
|---|---|
| **Get it running and ship your first slice** | [`docs/STEP-BY-STEP.md`](docs/STEP-BY-STEP.md) ← start here |
| What is built, and what is left | [`docs/TASKS.md`](docs/TASKS.md) |
| Find which file holds what | [`docs/notes/onboarding.md`](docs/notes/onboarding.md) |
| Know the conventions and decisions | [`CLAUDE.md`](CLAUDE.md) |

`CLAUDE.md` is loaded automatically by Claude Code, so an AI session in this repo already
has the conventions, decisions and glossary.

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
| `koordinator` | Координатор — create and publish конкурси; review annual doctoral progress reports |
| `sovet` | Совет на студиската програма |
| `strucen` | Стручен совет за докторски студии |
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
    workflow/      status machine vocabulary + the transition exception
    subjects/      pure subject-selection rules for the mentor's signing
    model/         JPA entities
    repository/    Spring Data repositories
    service/       operations (+ impl/)
    web/           controllers, one package per area
    config/        security, i18n, dev seed data
src/main/resources/
    db/migration/  Flyway — V1..V25, each citing the regulation article it enforces
    templates/     Thymeleaf
    messages*.properties   i18n (mk default, en)
docs/
    TASKS.md       project state: what is built, what is left, by slice
    STEP-BY-STEP.md    clone to running app, the build pattern, troubleshooting
    sources/       regulations.pdf, professor-spec.pdf, kni_doktorski_elaborat.pdf
                   — the source of truth (Macedonian)
    notes/         onboarding index, status machine, open regulatory questions
    notes/background/    settled reasoning, kept for the "why"
demo/              the course-demo briefing, runbook and SQL (see demo/README.md)
```

## The two rules that matter most

1. **The database enforces the regulations.** Deadlines, mentor capacity, anonymisation,
   list immutability and the legality of every status change are constraints and triggers,
   not just app code. Don't try to work around them — if the database says no, the
   Правилник says no.
2. **Never change an application's status with `save()`.** Always go through
   `ApplicationTransitionService`; it supplies the actor the audit trail requires and lets
   the database validate the move.

## Not in this repository

`reference/` (FINKI's `common-model` and `magisterski`) is gitignored. Everything verified
in them is recorded in `CLAUDE.md`, so you don't need them to work here.
