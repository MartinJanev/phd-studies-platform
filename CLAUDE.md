# CLAUDE.md — Doctoral Studies Management System (FINKI / UKIM)

## What this project is

A system for managing third-cycle (doctoral / PhD) studies at FINKI, UKIM.
It mirrors the existing university systems for other cycles. The first module in
scope is **admissions** (Запишување студенти на докторски студии): from opening a
call for applications through preliminary lists, appeals, final list, and enrollment.

Reference implementations (read-only, for conventions — do not copy blindly):
- `reference/common-model` — shared domain model used across FINKI systems
- `reference/magisterski` — the master's (second-cycle) system

**The PhD system is not a fork of `magisterski`.** Doctoral admissions have
different rules (mentor capacity, Стручен совет за докторски студии, anonymized
lists). Reuse the *conventions and the shared model*; re-derive the *domain*.

## Read these before starting work

This file is conventions and decisions — it deliberately does **not** track project state,
because state goes stale and decisions don't. It is therefore **not enough on its own.**

**At the start of a session, actually read these two.** They are what turn "I know the
conventions" into "I understand this project":

1. **`TASKS.md`** — **the single source of project state.** What is built, what is not, and
   every remaining task grouped into the five vertical slices, with sizes, blockers and
   done-when. It ends with a line-by-line coverage audit against the professor's spec. This
   is the most useful single file in the repo for planning work, and the file to update
   when you finish something.
2. **`STEP-BY-STEP.md`** — the commands, clone to running app, the demo accounts, the build
   pattern with real code for each of the six files a slice touches, and the troubleshooting
   list.

**And before you model anything, read the section of `docs/` that governs it** — the
Правилник and the professor's specification, not our notes about them. See
[Source documents](#source-documents) for the extraction command. Every derived
description in this repo — including `TASKS.md`'s coverage audit and the article citations
in existing migrations — is somebody's earlier reading, and a reading is not the source.
Reading the two pages that cover your slice takes about a minute and routinely turns up
requirements the audit records as done: Art. 20(5) says *"износот на школарината **и
другите давачки**"*, plural, which the audit ticked as ✅ against a single
`tuition_amount` column. **Cite the article, and make sure the article says it.**

Then, as needed:

| Question | File |
|---|---|
| Which file holds what; where does my code go; how do I name it | `docs/notes/onboarding.md` |
| Which statuses may follow which, and why | `docs/notes/transition-map.md` |
| Ambiguities in the Правилник that are **not** settled | `docs/notes/open-regulatory-questions.md` |
| Why guards live in the database | `docs/notes/background/guard-bypass-in-magisterski.md` |
| What D1–D6 looked like before they were decided | `docs/notes/background/transition-map-open-questions.md` |

**`docs/notes/background/` is settled reasoning, not a task list.** Read it for the *why*
behind something that already exists; never as work to do.

### ⚠️ Expect them to be somewhat stale — read them anyway

These are hand-maintained notes, and the code moves faster than they do. By the time you
read one, some of what it calls "still to build" will already exist, and a slice marked in
progress may be finished.

**That does not make them worth skipping.** What goes stale is the *status* of individual
items; what stays accurate is everything you actually need the context for — the domain, the
regulation articles behind each rule, why the slices are cut the way they are, which
entities map which tables, and the reasoning behind decisions. Read them for the
understanding, not as a task list.

**So: trust the reasoning, verify the status.** Before building anything a note tells you to
build, check that it doesn't already exist — `ls src/main/java/mk/ukim/finki/phd/model/`,
`ls src/main/resources/db/migration/`, and a quick grep are enough. `TASKS.md` is the
authority on what's done, and even it is only as fresh as its "Last verified" date.

**And when you finish something, update the note.** A stale doc is a small tax on the next
person; leaving it stale after you personally invalidated it is a real one.

**The app is built and runs.** It is not a greenfield schema project any more: there is a
working Spring Boot + Thymeleaf app with login, seven roles, self-registration, the
candidate portal (documents, mentor proposal), конкурс management, mentor consent, and
administration tools. Do not propose building what already exists.

## Working language

- Code, identifiers, comments, commit messages: **English**.
- Domain terms come from Macedonian source documents. Use the glossary below —
  do not invent new translations, and do not transliterate.
- User-facing strings: Macedonian, but always via i18n keys, never hardcoded.

## Glossary (MK → code term)

| Macedonian | Code term |
|---|---|
| конкурс | `Call` (admission call) |
| кандидатура / пријава | `Application` |
| кандидат | `Candidate` |
| студиска програма | `StudyProgram` |
| ментор | `Mentor` |
| Совет на студиска програма | `StudyProgramCouncil` |
| Стручен совет за докторски студии | `DoctoralStudiesBoard` |
| координатор | `Coordinator` |
| прелиминарна листа | `PreliminaryList` |
| конечна листа | `FinalList` |
| приговор | `Appeal` |
| шифра / код | `applicationCode` (anonymization code) |
| договор за студирање | `StudyContract` |
| услов | `EligibilityCondition` (U1–U5) |
| слободни места | `availableSlots` |
| просек | `gpa` — **per prior study, never a single combined average** (see below) |
| претходно завршено образование | `PriorEducation` |
| рок | `deadline` |

### `просек` is not one number (Art. 21)

Verified against the Правилник. Art. 21 aggregates two thresholds **differently over
the same prior studies**:

- **ECTS — збирно.** *"најмалку 300 ЕКТС-кредити од првиот и вториот циклус студии
  **збирно**"* → summed across cycles.
- **Просек — посебно.** *"просечен успех … (прв и втор циклус студии **посебно**,
  односно на интегрираните студии), од најмалку 8"* → **every cycle** must clear the
  bar on its own.

So `gpa` lives on `PriorEducation` (one row per completed prior study), and U2 is
`MIN(gpa) >= gpa_min`, not `AVG(...)`. A single `gpa` field on `Application` cannot
express this and **admits candidates the regulation excludes**: cycle I 7.90 +
cycle II 9.10 averages 8.50 and passes a naive `gpa >= 8.00` check, while Art. 21
takes 7.90 and rejects. Demonstrated in `src/test/resources/db/V1_constraint_tests.sql`.

## Domain rules that must never be violated

These come from the regulations, not from preference. Treat them as invariants
and enforce them in the domain layer, not just the UI.

1. **Anonymization.** Published preliminary and final lists must show
   `applicationCode`, never the candidate's name. The code↔identity mapping is
   visible only to the candidate and the study program council.
2. **Mentor capacity.** No candidate may be accepted beyond the free-slot capacity
   of accredited mentors. Admission count must reconcile with mentor slots and the
   call's `availableSlots`.
3. **Final list immutability.** Once published, the final list is immutable except
   through an explicit, audited administrative procedure.
4. **Deadlines are hard.** Submission, appeal, and enrollment actions are rejected
   outside their configured windows. Deadlines live on the `Call`, never in code.
5. **Every rejection is structured.** An `INELIGIBLE` outcome must carry a machine-
   readable reason code (insufficient ECTS, insufficient GPA, no valid English
   proof, prior studies not appropriate, incomplete documents, no mentor capacity,
   additional conditions unmet), not free text alone.
6. **Full audit trail.** Every status change records actor, timestamp, and reason.
   Decisions on appeals and eligibility are legal acts.
7. **Configuration over code.** Conditions, criteria, required documents, slot
   counts, and deadlines are configured per `Call` / per `StudyProgram`. Never
   hardcode a threshold — including GPA 8.00 / 7.50 and ECTS 300/360.

## Eligibility conditions

- **U1** — appropriate prior education (300 ECTS across cycles I+II; old-system
  postgraduate with 60 credits recognized; regulated professions ≥300 ECTS;
  integrated studies 360 ECTS).
- **U2** — GPA ≥ 8.00; exceptionally ≥ 7.50 if the program/council defines an
  exception rule.
- **U3** — English at B2 or equivalent; multiple proof types (Faculty of Philology
  certificate, international certificate, prior degree taught in English).
- **U4** — appropriateness of prior studies: a **human decision** by the study
  program council, with a workflow state. Not auto-computable.
- **U5** — additional per-program conditions, configurable.

Model these as evaluable rules with three outcomes: `ELIGIBLE`,
`ELIGIBLE_WITH_EXCEPTION`, `INELIGIBLE`.

## Application status machine

`DRAFT → SUBMITTED → UNDER_ADMINISTRATIVE_REVIEW → UNDER_ACADEMIC_REVIEW →`
`ELIGIBLE | INELIGIBLE → RANKED → PRELIMINARY_ACCEPTED | PRELIMINARY_REJECTED →`
`APPEAL_SUBMITTED → FINAL_ACCEPTED | FINAL_REJECTED → ENROLLED`

`WITHDRAWN` is reachable from most states. Transitions are explicit and guarded —
no ad-hoc status assignment anywhere in the codebase.

`Call` has its own lifecycle: `DRAFT → PUBLISHED → ACTIVE → CLOSED → ARCHIVED`,
with versioning.

## Actors

Seven are implemented, as `ActorRole` (`workflow/ActorRole.java`) and as Spring Security
roles of the same name:

| `ActorRole` | Macedonian | Notes |
|---|---|---|
| `CANDIDATE` | Кандидат | Acts only on their own application |
| `ADMIN_OFFICE` | Административна служба | Document completeness |
| `COORDINATOR` | Координатор | Конкурс setup; **also** academic review — see below |
| `MENTOR` | Ментор | Art. 31 consent. Performs no status transition of its own |
| `SP_COUNCIL` | Совет на студиската програма | The legal acts (Art. 23(1)) |
| `DOCTORAL_BOARD` | Стручен совет за докторски студии | Authors every `FINAL_*` |
| `SYSTEM_ADMIN` | Систем администратор | Unrestricted (V10); still fully audited |

`WebsiteAdministrator` appears in the professor's spec but is **not implemented** and has
no `ActorRole` — publishing to the website is out of scope for now.

Authorization is role-based and enforced per transition, in the database
(`allowed_transition`, keyed on actor role), with `SecurityConfig` as a coarse outer gate.

## ⚠️ Deliberate ambiguities — do not resolve these in code

**Read this before you "clean up" anything that looks redundant.** The source documents
genuinely contradict each other in places. Where they do, we have deliberately encoded
**both** readings and left the question open, rather than guessing. That duplication is a
decision, not an oversight, and removing it would be a regression.

**The rule that follows from it: never hardcode an actor role. Take it from
`CurrentUser`.** The two exceptions, where the role is genuinely unambiguous, are a
candidate acting on their own application (`CANDIDATE`) and the administrative override
(`SYSTEM_ADMIN`).

```java
// ✅ adapts for free when the professor settles the question
transitions.transition(id, ApplicationStatus.ELIGIBLE,
                       currentUser.role().orElseThrow(), currentUser.requireUsername());

// ❌ freezes a guess into code, in a place nobody will remember to grep
transitions.transition(id, ApplicationStatus.ELIGIBLE, ActorRole.SP_COUNCIL, user);
```

### 1. Who performs the academic review — координатор or совет? *(both are permitted)*

The professor's specification says three different things:

- the **validation** section gives *соодветност, просек, дополнителни критериуми* to the
  **КООРДИНАТОР**;
- the **use-case list** gives *академска проверка, оцена на исполнетост на услови,
  рангирање* to the **СОВЕТ**;
- the **workflow (Фаза 3)** says *"Совет/комисија"* and never mentions the coordinator.

**Encoded:** `V12__coordinator_academic_review.sql` grants the transitions to *both*
`COORDINATOR` and `SP_COUNCIL`. So if you see two roles able to do the same thing, that is
why — do not remove one to make it tidy.

The same ambiguity applies to **who creates a конкурс** (use-case list says координатор,
workflow Фаза 1 says совет). Both are permitted, for the same reason.

**How it gets settled:** empirically, not by re-reading the document. Every transition
records the role that performed it, so after real use:

```sql
SELECT actor_role, to_status, count(*) FROM application_status_change GROUP BY 1, 2;
```

**Cost to settle:** one migration deleting rows from `allowed_transition`, plus one line in
`SecurityConfig`. That cost stays low *only* while nobody hardcodes a role.

### 2. Four unanswered regulatory questions

None are answered. Each is recorded in `docs/notes/open-regulatory-questions.md` with the
reading currently encoded and what breaks if it is wrong:

1. **One конкурс per academic year?** Encoded as `UNIQUE (academic_year)`. Wrong if a
   supplementary второ уписно рок is legal.
2. **Which of Art. 27(2)'s two lists is appealable?** Art. 28(1) says "листата", singular,
   but two lists exist. Decides whether `Appeal` may attach to any application.
3. **What is "верзионирање на конкурсот"?** Encoded as a Hibernate `@Version` lock counter.
   If a superseded published конкурс must stay retrievable, that is the wrong mechanism
   and it needs a temporal table.
4. **раководител vs координатор — one role or two?** Art. 32(2) has the раководител sign
   the договор; the spec names the координатор. Not in the glossary, deliberately.

### 3. The status machine runs on reversible defaults

`docs/notes/transition-map.md` records decisions **D1–D6**, taken as the most logical
reading and explicitly *not* settled law. They are cheap to reverse because the edges are
**rows** in `allowed_transition`, so a correction is an `INSERT`/`DELETE` in a later
migration, never a logic rewrite. Keep it that way.

### If you hit a new ambiguity

Do **not** invent a rule — these are legal acts. Add the question to
`open-regulatory-questions.md`, encode the cheapest reversible reading if something must
exist to proceed, mark it as an assumption, and say so in the PR.

## Source documents

- `docs/regulations.pdf` — the Правилник (~26 pages), and `docs/professor-spec.pdf` — the
  specification with use-case diagrams. **These are the source of truth.** When code and
  these documents disagree, the documents win. Do not modify either file.
- When implementing a rule, cite the article/section it comes from in a comment.

**They are scanned two-column PDFs, so read them as text.** `poppler` provides the tool
(`brew install poppler` / `apt install poppler-utils`); `-layout` is what keeps the two
columns readable:

```sh
pdftotext -layout docs/regulations.pdf /tmp/reg.txt      # Art. 20 is around line 430
pdftotext -layout docs/professor-spec.pdf /tmp/spec.txt  # "Управување со конкурс" ~line 66
grep -n "Член 2[0-9]" /tmp/reg.txt                       # find an article
```

**The two documents are not the same document, and neither one is complete.** The spec is
the system's requirements; the Правилник is the law behind them. Where the spec restates
the law it sometimes *adds* to it — its Art. 20(5) list is introduced as *"произлегува од
член 20 став 5"* and then includes академска година, назив на конкурс, организатор/единица
and листа на ментори, none of which appear in Art. 20(5) itself. So:

- **Building a feature:** the spec is your requirement list.
- **Enforcing a rule:** the Правилник is the authority, and it is what a citation in a
  migration or a comment must point at. If the rule only exists in the spec, say so —
  cite the spec, not an article that does not contain it.
- Where they conflict rather than merely differ, that is a question for the professor, not
  a judgement call. See [the deliberate-ambiguities section](#️-deliberate-ambiguities--do-not-resolve-these-in-code).

## Stack and conventions

Everything below was verified in `reference/`. Where the two references disagree,
both readings are given. Where a convention is *absent* there, that is stated —
absence is a decision we have to make, not a detail to copy.

Findings are marked **Finding:**; binding project decisions are marked
**Decision:**. A Decision overrides the reference repos even where they are
consistent. Do not re-litigate a Decision from what `reference/` does.

### ⚠️ Decision: we own our database. Do not follow the reference's DB pattern.

**This is the most important entry in this file. It overrides the reference repos.**

**This system uses its own standalone database.** We have no access to FINKI's
database. This is a **self-contained project**.

The reference repos share one database (`finki-services-db`) and consume
common-model by **copying source**, with the **schema as the inter-service
contract** — common-model owns all 152 Flyway migrations, and every other service
runs `ddl-auto=validate` against a schema it does not control.

**We do not follow that pattern.** Specifically:

- **We own our schema and our own Flyway migrations.** Migrations live in this
  repo. We are not downstream of common-model's migration chain, and nothing here
  boots against `finki-services-db`.
- **`common-model` is a reference for conventions and entity modeling only.** Read
  it for how entities are shaped and named. Take what fits doctoral admissions and
  **leave the rest**. Do not treat its schema as ours, its migration numbering as
  ours, or its 106 entities as a menu to import.
- Consequently the reference's `ddl-auto=validate` + shared-credentials +
  "no changes to the database connection configurations are allowed" setup does
  **not** apply to us. We configure our own datasource.

**Context that shapes all schema work: this is a demo project for a databases
course. The data model is the primary deliverable.** Therefore:

- Prioritize a **well-normalized, properly constrained schema**. Real foreign keys.
  Check constraints. Unique constraints on things like `applicationCode`.
- **Enforce the invariants above at the database level wherever possible, not only
  in application code.** The domain layer still enforces them (that requirement
  stands) — but a rule that *can* be expressed as a DB constraint *should* also be
  one. Deadlines, slot capacity, anonymization-code uniqueness, and the legality of
  a status value are all candidates.
- **The audit trail is a first-class part of the schema**, not an application-layer
  afterthought and not a serialized-JSON blob (see the `TrackedHistoryEntity`
  finding below — that is what we are *not* doing). Actor, timestamp, and
  structured reason are columns with constraints.

### Language, framework, build

**Ours, for the avoidance of doubt** (from `pom.xml` — the versions further down this
section are *findings about the references*, not our configuration):

| | |
|---|---|
| Java | **17** (the build refuses anything else) |
| Spring Boot | **3.3.5** via `spring-boot-starter-parent` |
| Database | **PostgreSQL 17**, ours alone — see the standalone-database decision |
| Maven wrapper | **3.8.7**, committed; no local Maven install needed |
| Testcontainers | pinned to **1.21.4**, overriding Boot's managed 1.19.8 (see Commands) |

The references, for comparison:

- **Java 17** (`<java.version>17</java.version>` in both POMs). Docker images are
  `openjdk:17.0.2` (common-model) / `openjdk:17` (magisterski).
- **Spring Boot** via `spring-boot-starter-parent`: **3.1.0** in common-model,
  **3.1.3** in magisterski. Neither pins Spring Boot centrally — each service picks
  its own parent version.
- **Maven** with the wrapper committed (`./mvnw`). Wrapper distributions differ:
  **3.9.4** (common-model), **3.8.7** (magisterski).
- **Lombok** on entities everywhere, and excluded from the Spring Boot repackage
  plugin in both POMs.
- Not a multi-module build. **Each service is its own standalone single-module
  Maven project** with `src/main/java` + `src/main/resources`. There is no parent
  aggregator POM and no `<modules>` anywhere. The PhD system should be a new
  standalone repo in the same shape, not a module added to either reference.

### Coordinates and package naming

**Decision: `mk.ukim.finki` / `phd-admissions`, base package `mk.ukim.finki.phd`.**
Settled and in use — this is not an open question.

| | our project | common-model | magisterski |
|---|---|---|---|
| groupId | **`mk.ukim.finki`** | `mk.ukim.finki.wp` | `vp` |
| artifactId | **`phd-admissions`** | — | — |
| base package | **`mk.ukim.finki.phd`** | `mk.ukim.finki.wp.commonmodel` | `vp.magisterski` |

Chosen 2026-08-01, and documented in a comment at the top of `pom.xml`: the institutional
reverse-DNS `mk.ukim.finki`, dropping the reference's `wp` (**Web Programming**) segment,
because this is a databases-course project. The two references disagreed with each other
and nothing in either explained the divergence, so neither was binding.

- common-model organizes **by domain area** directly under the base package
  (`accreditations`, `enrollments`, `nns`, `requests`, …) — 163 files, no
  `model`/`service`/`web` split.
- magisterski organizes **by layer**: `model/{magister,shared,accreditations,
  enumerations,dtos,exceptions}`, `repository`, `service` (interface) +
  `service/impl` (implementation), `service/transition`, `web` + `web/dto` +
  `web/model`, `config`, `specifications` — 96 files.

**Decision: follow magisterski's layered structure.** This is the chosen convention
for the PhD system, not a suggestion — `model/…`, `repository`, `service` +
`service/impl`, `web`, `config`. Do not organize by domain area the way
common-model does.

One carve-out: magisterski puts DTOs in **two** places (`model/dtos` and
`web/dto`) with no visible rule distinguishing them. **Decision: use `web/dto`
only**, for DTOs that cross the web boundary. Do not create `model/dtos`.

### How magisterski consumes common-model — **by copy, not dependency**

This is the single most important finding, and it is not what the naming suggests.

- magisterski's POM has **no dependency on common-model**. Nothing under
  `magisterski/src` references `commonmodel` or `mk.ukim.finki.wp` at all
  (verified by grep — zero hits). common-model is not published or consumed as an
  artifact by magisterski.
- Instead, a **subset of common-model classes is copied** into
  `vp.magisterski.model.shared` (`Professor`, `ProfessorTitle`, `Room`, `RoomType`,
  `Student`, `StudyProgram`, `User`, `UserRole`) and
  `vp.magisterski.model.accreditations` (`StudyCycle` only) — 9 of common-model's
  163 classes.
- The copies have **diverged**. `Student` adds `displayName()`. `StudyProgram` adds
  `durationYears`, `graduationTitle`, `graduationTitleEn`, `studyCycle`,
  `coordinator`, and `descriptiveName()` — fields common-model's `StudyProgram`
  does not have. So the copies are not stale duplicates; they are local extensions
  of a shared table.

What actually binds the services together is **the database, not the code**: both
`application.properties` point at the same `finki-services-db`, and both run
`spring.jpa.hibernate.ddl-auto=validate` against it. common-model owns the schema;
each service maps the slice of it that it needs.

**Decision: the PhD system owns its own tables.** We do not extend shared tables,
and there is no schema-compatibility constraint on us, because we are not on their
database (see the standalone-database decision above).

Doctoral admissions has entities with **no analogue in the master's system** —
mentor consent, `DoctoralStudiesBoard` (Стручен совет) decisions, appeals, and
anonymization codes. These are the substance of the module. There is nothing to
extend even if we wanted to.

So the copy-the-shared-classes pattern applies to us **only** as "re-model what we
need in our own package, informed by how common-model shaped it." A copied
`Student` or `StudyProgram` here is **our** entity in **our** schema, free to
diverge — not a mirror of a table someone else owns. Note the references already
diverge their copies from common-model, so even there the copy is not a mirror.

### Persistence and migrations

> **These are findings about the references, not our setup.** We own our schema and
> migrations (see the standalone-database decision above). Read this section for
> *conventions worth keeping* — the entity style, the read/write split — not for how
> our database is wired, and **not** for migration naming (see the decision below).

**Decision: migration files use plain sequential integers.**

```
V1__initial_schema.sql
V2__<description>.sql
V3__<description>.sql
```

**Current state: V1–V14 are applied. The next free number is V15.** There is **no V13** —
the number was skipped while numbering and no such file ever existed in any branch. Nothing
is missing; don't go looking for it. Claim your number in the group chat before writing a
migration, so two people don't both create a V15. Every migration cites in a header comment
the article of the Правилник it enforces. **Never edit an applied migration** — Flyway
checksums them and will refuse to start.

**Do not adopt common-model's `V1_<n>__` scheme.** It is an artifact of their
accumulated history, and Flyway parses it as **version 1.150**, not 150 — the
underscore is a minor-version separator, so their entire chain is 152 point
releases of version 1. We start clean and have no reason to inherit that.

- **PostgreSQL 17** (`postgres:17` in common-model's `docker-compose.yml`), exposed
  on host port **54322**, database `finki-services-db`, user `finki_admin`.
  Credentials are committed in plaintext in both `application.properties` and the
  compose file. common-model's README states **"No changes to the database
  connection configurations are allowed."**
- **Flyway, owned exclusively by common-model.** `flyway-core` is a dependency of
  common-model only. All **152 migrations** live in
  `common-model/src/main/resources/db/migration`, versioned `V1_<n>__<name>.sql`
  (note the **single-underscore `V1_` prefix with a flat integer**, currently up to
  `V1_150`, *not* semantic `V1_1__`). magisterski has **no `db/` directory and no
  Flyway dependency at all**.
- Migrations are applied by **running the common-model Spring Boot app**, not by a
  Maven goal. Its README: `git pull`, then run common-model — "This should be done
  regularly in order to have the latest data."
- Both services use `spring.jpa.hibernate.ddl-auto=validate` and
  `PostgreSQLDialect`. **No service creates or alters schema at runtime.**
- ID generation is inconsistent: bare `@GeneratedValue` (38 occurrences) dominates
  over explicit `GenerationType.IDENTITY` (13) and one `SEQUENCE` with a named
  generator. Bare `@GeneratedValue` on Hibernate 6 means `SEQUENCE`. Pick one
  strategy for the PhD module and use it consistently.
- Entity style: `@Getter @Setter @NoArgsConstructor` on essentially every entity,
  usually with `@ToString` and `@AllArgsConstructor`; `@Data` is rare (3 uses).
  `equals`/`hashCode` are hand-written in the Hibernate-safe form
  (`Hibernate.getClass(...)` comparison, ID-based equality, `getClass().hashCode()`).
- **Read/write split via two entities on one table:** `MasterThesisAggregate` is
  the read-write aggregate root; `MasterThesisView` maps the same `master_thesis`
  table with `@Immutable` for list/query screens. Useful pattern for our
  preliminary/final list screens.
- `JpaSpecificationRepository<T, ID>` (a `@NoRepositoryBean` interface) plus
  `FieldFilterSpecification` is how filtered/paged queries are built.
- `TrackedHistoryEntity` (`@MappedSuperclass` in common-model) offers audit-ish
  history by serializing entity state to a `historyJson` element collection on
  `@PrePersist`/`@PreUpdate`. **Only 6 of 106 entities use it**, and the
  user-attribution code is *commented out* with `// todo: uncomment in the target
  project`. **Do not rely on it for our audit-trail invariant** — it does not
  record an actor as shipped, and it stores whole-state snapshots rather than
  structured reasons. magisterski instead uses a dedicated
  `MasterThesisStatusChange` entity (timestamp, `nextStatus`, `statusChangedBy`
  user, free-text `note`, `approved`), which is much closer to what we need — but
  note its reason is **free text only**, which our invariant #5 forbids.

### Status machine and transitions (directly relevant to our domain)

magisterski models its workflow in the `MasterThesisStatus` enum, where **each
constant carries its own ordinal number, its next status, and the `Set<AppRole>`
allowed to act on it**. Transition side effects live in
`service/transition/handlers/*` (14 handlers), each implementing
`ThesisStatusTransitionHandler` (`handle(thesis, status)` / `canHandle(status)`),
discovered by Spring via `ThesisTransitionHandlerRegistry`, which selects the
first handler matching the target status. `AbstractTransitionHandler` supplies
shared notification-recipient lookups.

**Finding: the registry does not support guards. Verified — do not reuse it as
one.** Our transitions need role *and* deadline checks, not just source→target
validity, and the registry can express none of the three:

- `canHandle(to)` receives **only the target status** — no `from`, no actor, no
  clock. It cannot decide whether a transition is *permitted*, only which handler
  is *interested* in the destination.
- `handle(thesis, status)` returns **void**. A handler has no way to veto.
- Decisively: the only call site is `MasterThesisServiceImpl.sendNotification(…)`
  (line 464), which runs **after** `action.accept(thesis)` and
  `masterThesisAggregateRepository.save(thesis)` in `processWorkflowAction`. The
  registry fires **after the transition has already happened and been persisted.**
  It is a post-transition notification dispatcher, not a gate. All 14 handlers send
  email.

**Decision: we build our own guard mechanism.** The registry pattern may still be
reused *for its actual job* — dispatching side effects after a committed
transition — but never as the thing that decides whether a transition is legal.

**The precedent worth taking is elsewhere:** `MasterThesisAggregate
.validateStatusChange(user, nextStatus)` (line 536) is a real guard and is close
to the shape we need — it checks, in order, (1) the **deadline**
(`masterThesisDueDate`, throws if `LocalDate.now()` is past it), (2) **from→to
validity** via `validateStatusTransition(newStatus)`, which does consult
`this.status`, and (3) the **actor's role** via `checkPermission(user, nextStatus)`
against the enum's `allowedFor` set. That is deadline + transition + role in the
domain layer — exactly our three requirements.

But note **it is applied inconsistently**, which is the trap to avoid. It guards
exactly one write path — the private `recordStatusChange` (line 509), which 23
workflow methods correctly route through. Its only other caller is `shouldDisplay`
(line 661), a **UI predicate** that wraps it in try/catch to decide whether to
render a button. Meanwhile `changeStatus` (line 158) — a **public** state-mutating
method — does not call it at all, substituting an ad-hoc
`isAdmin || isLegalAdmin || isStudentService` check and skipping the deadline and
from→to checks entirely. It is reachable from `POST /admin/to-status/{thesisId}`
with a client-supplied target status. So the funnel design is sound and one
sibling method defeats it.

Our invariant ("transitions are explicit and guarded — no ad-hoc status assignment
anywhere") requires the guard be **unbypassable**: one funnel every transition goes
through, with no public mutator alongside it — and, per the standalone-database
decision, backed by DDL constraints so that no future code path can route around it
at all.

**Full trace, with line numbers: `docs/notes/background/guard-bypass-in-magisterski.md`.**
Read it before designing our transition guard.

Also relevant: `MasterThesisStatusChangeServiceImpl` is ~90% commented-out dead
code, and its one live method is a stub with `//TODO` branches. Do not read it as a
pattern.

**Finding: no i18n exists in either reference.** The enum embeds hardcoded
Macedonian display strings (`"23. Студентска служба архивира и валидира."`), and
there is no `messages*.properties` and no `MessageSource` anywhere. Our i18n-keys
rule is therefore a deliberate deviation with no precedent to copy — we own the
setup.

### Web and security

**Decision: the deliverable is a working frontend+backend app, built as one
server-rendered Spring Boot + Thymeleaf application — not a separate SPA + REST
backend.** (Decided 2026-08-01.) The schema stays the primary/graded artifact, but a
running app on top of it is required, not optional. Chosen because the team is five
generalists: one Java + Maven stack and one build with no second (Node) toolchain, and
the `reference/magisterski` repo is a worked example of exactly this shape (Spring MVC
`@Controller` + Thymeleaf views, Spring Security). The frontend and backend live in the
same project; there is no JSON API layer to design or a separate frontend to deploy.

- Server-rendered **Thymeleaf** (77 templates, 18 static assets) with
  `thymeleaf-layout-dialect` 3.2.1 and `thymeleaf-extras-springsecurity6`. Spring
  MVC `@Controller` returning view names; no REST API layer.
- **Spring Security with CAS** (`spring-security-cas`) under a `cas` profile;
  `SecurityConfiguration` (`@Profile("!cas")`) falls back to HTTP Basic locally.
- **Authorization is URL-pattern-based**, centralized in `AuthConfig.authorize()`
  with `requestMatchers(...).hasAnyRole(...)`. There is exactly **one**
  `@PreAuthorize`-style usage in the whole codebase. Our requirement that
  authorization be "enforced per transition" is *not* met by this pattern —
  URL-level roles cannot express "this role may perform this transition from this
  state." Expect to enforce in the domain layer and treat `AuthConfig` as a
  coarse outer gate only.
- Other notable deps in magisterski: `spring-boot-starter-mail`, Apache POI
  (`poi-ooxml` 5.2.3), iText 5 (`itextpdf` 5.5.13.3), `poi-tl` 1.12.1 and
  xdocreport for generating .docx/.pdf decisions from templates in
  `templates/word/`. Log4j2 api/core 2.20.0 are pulled in explicitly alongside
  Boot's default logging.
- `@EnableScheduling` + `@EnableAsync` on the application class; scheduled jobs in
  `service/scheduler`.

### Testing

**Finding: the reference repos have no testing convention.** Each contains exactly
**one** test file, and both are the untouched generated `contextLoads()` stub
(`CommonModelApplicationTests`, `MagisterskiApplicationTests`). There are **no**
unit tests, no `@DataJpaTest`, no Testcontainers, no fixtures, and no test profile
or in-memory DB (magisterski's `application.properties` has a commented-out
`#spring.profiles.active=h2` with no such profile present). CI never runs tests —
the Dockerfiles build with `-DskipTests`.

**Decision: we set our own. JUnit 5 + Spring Boot Test** (`spring-boot-starter-test`
is already on the classpath in both references and brings JUnit 5, AssertJ, and
Mockito).

**Mandatory coverage — not aspirational:**

1. **Every eligibility rule** — U1–U5, each across all three outcomes
   (`ELIGIBLE`, `ELIGIBLE_WITH_EXCEPTION`, `INELIGIBLE`).
2. **Every state transition, including every rejection path.** Rejection paths are
   what get audited; an untested `INELIGIBLE` path is a defect. Cover the guard
   itself: wrong role rejected, out-of-window action rejected, illegal from→to
   rejected.
3. **Every database constraint.** Each foreign key, check constraint, and unique
   constraint (notably on `applicationCode`) gets a test proving the database
   rejects the violation — the constraint is the deliverable, so a constraint
   without a test asserting it *fires* is unverified. These require a real
   Postgres, not H2, since we test PG-level constraint behavior.

Design constraint that follows: keep the eligibility rules and transition guards
as **pure domain code testable without Spring or a database**, so that (1) and (2)
run fast and in isolation, and only (3) pays for a database.

### CI/CD

`.gitlab-ci.yml` (magisterski): on `main`/`dev` only, `docker build` → push to
`$CI_REGISTRY/$CI_PROJECT_PATH/$CI_PROJECT_NAME:latest` and `:$CI_COMMIT_BRANCH`,
then deploy by `curl -X POST` to a `$WEBHOOK_URL_DEV` / `$WEBHOOK_URL_PROD`
webhook. Both Dockerfiles are the same two-stage `./mvnw install -DskipTests`
build with `ENTRYPOINT java -jar -XX:+ExitOnOutOfMemoryError /app.jar`.

**Finding: the references use gitflow.** Per common-model's README — branch from
`dev`, MR back into `dev` with the professor as reviewer, **max 30 changed files
per MR**.

**Decision: feature branches + pull requests into `main`. This is a five-person
team.** (Superseded 2026-08-01. An earlier version of this decision said "work
directly on `main`, solo project" — that premise is now false: the project is shared
by five collaborators, and concurrent commits to `main` would conflict and clobber.)

The workflow:

- **Branch before committing.** Short-lived feature branches off `main`, one per task
  or workflow phase. Do not commit straight to `main`.
- **Open a PR into `main`**, reviewed by at least one colleague before merge. The
  general "if on the default branch, branch first" default now **applies** here —
  including for the assistant's own commits.
- Keep changes **small and reviewable** — the reference's 30-changed-files-per-MR cap
  is a good instinct for this team too.
- Keep commit messages substantive enough that decisions survive outside the
  conversation that produced them.

We do **not** adopt a separate long-lived `dev` branch (the reference's full gitflow)
unless the course requires it — GitHub-flow (feature branch → PR → `main`) is enough
for a team this size. Revisit if the professor mandates the `dev`-based flow.

**Service registry:** `common-model/src/main/resources/registry/services.csv` is
the tab-separated list of all FINKI services with assigned ports (magisterski =
9005; allocations run 9001–9028). Deployment uses
`registry/docker-compose-template.yml`, where `###` is the service name and `90$$`
the port, bound to `127.0.0.1`. **There is no `phd`/`doktorski` entry yet** — a
port must be requested/assigned before deployment.

## Commands

All commands are `./mvnw` from the repo root (on Windows: `mvnw.cmd`, or `./mvnw` in Git
Bash); the wrapper is committed (Maven 3.8.7), so no local Maven install is needed.
**Java 17 is required** — the default JDK on a dev
machine may be newer, so point the build at a JDK 17. The team is on mixed OSes, so set
`JAVA_HOME` the way your platform expects:

```sh
# macOS
export JAVA_HOME="$(/usr/libexec/java_home -v 17)"
# Linux (adjust the path to your JDK 17 install; or use sdkman: `sdk use java 17...`)
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
# Windows PowerShell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17"
```

```sh
# Compile (fast feedback, no tests)
./mvnw -q test-compile

# The pure eligibility unit tests — no Docker, run in ~0.05s
./mvnw -Dtest=EligibilityEvaluatorTest test

# The full suite. SchemaConstraintsTest uses Testcontainers, so DOCKER MUST BE RUNNING:
# it boots a real PostgreSQL 17, Flyway applies V1..Vn, then Hibernate ddl-auto=validate
# checks the JPA entities against the schema.
./mvnw test
```

**Running the app.** It needs a database matching the defaults in
`src/main/resources/application.properties` (`phd`/`phd`/`phd` on port 5432), and the `dev`
profile to seed demo data — without `dev` there are no accounts and every screen is behind
a login:

```sh
docker run -d --name phd-db \
  -e POSTGRES_USER=phd -e POSTGRES_PASSWORD=phd -e POSTGRES_DB=phd \
  -p 5432:5432 postgres:17-alpine

./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Then http://localhost:8080. Demo accounts are all password `lozinka`: `ana` (candidate),
`sluzba`, `koordinator`, `sovet`, `strucen`, `mentor`, and `admin` (switches into any
role). `?lang=en` / `?lang=mk` switches language; Macedonian is the default.
**`STEP-BY-STEP.md` has the full walkthrough** — prefer sending people there over
re-deriving it.

**Docker / Testcontainers gotcha (already handled, but know it exists):** Docker Engine 29
dropped API versions below 1.44, and Spring Boot's pinned Testcontainers (1.19.8) speaks
1.43, so it fails with "Could not find a valid Docker environment" — which *looks* like a
socket problem but is version skew. We override `testcontainers.version` to **1.21.4** in
`pom.xml` to fix it. If a future engine raises its floor again, bump that property.

**The interim SQL test files** (`src/test/resources/db/V*_tests.sql`) are run by hand
against a throwaway container while iterating on a migration; they are being ported to
JUnit + Testcontainers over time. To run one:

```sh
docker run -d --name phd-db -e POSTGRES_PASSWORD=test -e POSTGRES_DB=phd -p 55432:5432 postgres:17-alpine
for f in src/main/resources/db/migration/V*.sql; do psql "postgresql://postgres:test@localhost:55432/phd" -f "$f"; done
psql "postgresql://postgres:test@localhost:55432/phd" -f src/test/resources/db/V1_constraint_tests.sql
docker rm -f phd-db
```

**Migrations** are plain Flyway files in `src/main/resources/db/migration` (`V1__`, `V2__`,
…); Spring Boot applies them automatically on app/context start. There is no separate
migrate goal, and nothing here touches FINKI's `finki-services-db` — we own our database.

**Lint/format: none configured.** Match the surrounding style by hand.

## How to work in this repo

**Before starting:** check `TASKS.md` for whether the thing already exists, and
`STEP-BY-STEP.md` §10 for the pattern to copy. The app is built and runs —
this is not greenfield.

- Read `docs/` before proposing domain changes. Ask when the regulation is
  ambiguous rather than inventing a rule — most ambiguities are real and need the
  professor's answer. See the deliberate-ambiguities section above before "fixing"
  anything that looks redundant.
- Follow `reference/` conventions for structure and naming. If deviating, say why.
- Prefer small, reviewable changes. One module or one workflow phase at a time.
- Write tests for every eligibility rule and every state transition, including the
  rejection paths — those are what get audited.
- Never weaken an invariant above to make a test pass.
- Do not modify anything under `reference/` or `docs/`. (`docs/notes/` **is** editable and
  should be kept current — the restriction is on the two source PDFs.)

**The four rules that are violated most often, in order:**

1. **Never change an application's status with `save()`.** Always
   `ApplicationTransitionService` — it supplies the actor the audit trail requires, and the
   database rejects anything else anyway.
2. **Never hardcode an actor role.** Take it from `CurrentUser`. (Exceptions: `CANDIDATE`
   on their own application, `SYSTEM_ADMIN`.)
3. **Never hardcode a user-facing string.** Add the key to **all three** of
   `messages.properties`, `messages_en.properties`, `messages_mk.properties`.
4. **Never hardcode a legal number.** GPA 8.00/7.50, ECTS 300/360 and every deadline are
   configured per `Call` / per `StudyProgram`.

**Git:** feature branch → PR into `main`. Never commit to `main`. `.github/CODEOWNERS` is
`* @avonamolos`, so every PR routes to her automatically and she is the only approver.
