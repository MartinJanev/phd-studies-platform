# Докторски студии — систем за запишување (FINKI, UKIM)

Admissions system for third-cycle (doctoral) studies at FINKI, UKIM: from opening a
конкурс through preliminary lists, appeals, the final list, and enrollment.

Spring Boot 3.3 · Java 17 · PostgreSQL 17 · Thymeleaf · Flyway

## Start here

| If you want to… | Read |
|---|---|
| Understand the project and pick up the work | [`docs/notes/onboarding.md`](docs/notes/onboarding.md) |
| Know which slice is yours to build | [`docs/notes/work-split.md`](docs/notes/work-split.md) |
| Know the conventions and decisions | [`CLAUDE.md`](CLAUDE.md) |
| Know which slice is yours | [`docs/notes/work-split.md`](docs/notes/work-split.md) |

`CLAUDE.md` is loaded automatically by Claude Code, so an AI session in this repo already
has the conventions, decisions and glossary.

## Prerequisites

- **Java 17** (the build refuses anything else)
- **Docker** — the tests boot a real PostgreSQL 17 via Testcontainers
- **poppler** (`brew install poppler` / `apt install poppler-utils`) — only if you need to
  read the PDFs in `docs/`; they're the legal source of truth and are scanned text.

## Run it

```sh
# 1. Point the build at Java 17
export JAVA_HOME="$(/usr/libexec/java_home -v 17)"          # macOS
# export JAVA_HOME=/usr/lib/jvm/java-17-openjdk             # Linux
# $env:JAVA_HOME = "C:\...\jdk-17"                          # Windows PowerShell

# 2. A database
docker run -d --name phd-db \
  -e POSTGRES_USER=phd -e POSTGRES_PASSWORD=phd -e POSTGRES_DB=phd \
  -p 5544:5432 postgres:17-alpine

# 3. The app, with demo data
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev \
  -Dspring-boot.run.arguments="--spring.datasource.url=jdbc:postgresql://localhost:5544/phd --spring.datasource.username=phd --spring.datasource.password=phd"
```

Then open **http://localhost:8080** — Flyway builds the schema on start.

### Demo accounts (dev profile only)

All use the password **`lozinka`**:

| Username | Role |
|---|---|
| `ana` | Кандидат — apply, add prior education, submit |
| `sluzba` | Административна служба |
| `koordinator` | Координатор |
| `sovet` | Совет на студиската програма |
| `strucen` | Стручен совет за докторски студии |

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
    model/         JPA entities
    repository/    Spring Data repositories
    service/       operations (+ impl/)
    web/           controllers, one package per area
    config/        security, i18n, dev seed data
src/main/resources/
    db/migration/  Flyway — V1..V9, each citing the regulation article it enforces
    templates/     Thymeleaf
    messages*.properties   i18n (mk default, en)
docs/
    regulations.pdf, professor-spec.pdf    the source of truth (Macedonian)
    notes/         onboarding, work split, analysis notes, open questions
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
