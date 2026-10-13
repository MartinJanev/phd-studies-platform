# How the reference repos are built — and what we took from them

**Settled reasoning, not a task list.** Read this when you are modeling an entity,
designing the transition guard, or wondering why a convention in `CLAUDE.md` is
phrased the way it is. Nothing here is work to do.

Moved out of `CLAUDE.md` on 2026-09-23: it is reference archaeology that matters
when you are actually reading `reference/`, not on every session. The **Decisions**
these findings produced stayed in `CLAUDE.md`; only the supporting evidence lives here.

Everything below describes `reference/common-model` and `reference/magisterski`.
Both are gitignored local checkouts. Do not modify either.

---

## How magisterski consumes common-model — by copy, not dependency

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

**What this produced:** the Decision in `CLAUDE.md` that the PhD system owns its own
tables. Doctoral admissions has entities with no analogue in the master's system —
mentor consent, `DoctoralStudiesBoard` decisions, appeals, anonymization codes — so
there is nothing to extend even if we wanted to. The copy-the-shared-classes pattern
applies to us only as "re-model what we need in our own package, informed by how
common-model shaped it." A copied `Student` or `StudyProgram` here is **our** entity
in **our** schema, free to diverge. Note the references already diverge their copies,
so even there the copy is not a mirror.

## Persistence conventions worth keeping

- **Read/write split via two entities on one table:** `MasterThesisAggregate` is the
  read-write aggregate root; `MasterThesisView` maps the same `master_thesis` table
  with `@Immutable` for list/query screens. Useful pattern for our preliminary/final
  list screens.
- `JpaSpecificationRepository<T, ID>` (a `@NoRepositoryBean` interface) plus
  `FieldFilterSpecification` is how filtered/paged queries are built.
- Entity style: `@Getter @Setter @NoArgsConstructor` on essentially every entity,
  usually with `@ToString` and `@AllArgsConstructor`. `equals`/`hashCode` are
  hand-written in the Hibernate-safe form (`Hibernate.getClass(...)` comparison,
  ID-based equality, `getClass().hashCode()`).
- ID generation is inconsistent across the references — bare `@GeneratedValue`
  dominates over explicit `GenerationType.IDENTITY`, with one named-generator
  `SEQUENCE`. Bare `@GeneratedValue` on Hibernate 6 means `SEQUENCE`. Hence the
  `CLAUDE.md` instruction to pick one strategy and hold to it.

## Why the transition registry is not a guard

magisterski models its workflow in the `MasterThesisStatus` enum, where **each
constant carries its own ordinal number, its next status, and the `Set<AppRole>`
allowed to act on it**. Transition side effects live in
`service/transition/handlers/*` (14 handlers), each implementing
`ThesisStatusTransitionHandler` (`handle(thesis, status)` / `canHandle(status)`),
discovered by Spring via `ThesisTransitionHandlerRegistry`, which selects the first
handler matching the target status. `AbstractTransitionHandler` supplies shared
notification-recipient lookups.

**The registry does not support guards. Verified — do not reuse it as one.** Our
transitions need role *and* deadline checks, not just source→target validity, and the
registry can express none of the three:

- `canHandle(to)` receives **only the target status** — no `from`, no actor, no
  clock. It cannot decide whether a transition is *permitted*, only which handler is
  *interested* in the destination.
- `handle(thesis, status)` returns **void**. A handler has no way to veto.
- Decisively: the only call site is `MasterThesisServiceImpl.sendNotification(…)`
  (line 464), which runs **after** `action.accept(thesis)` and
  `masterThesisAggregateRepository.save(thesis)` in `processWorkflowAction`. The
  registry fires **after the transition has already happened and been persisted.**
  It is a post-transition notification dispatcher, not a gate. All 14 handlers send
  email.

The registry pattern may still be reused *for its actual job* — dispatching side
effects after a committed transition — but never as the thing that decides whether a
transition is legal.

## The precedent worth taking, and the trap beside it

`MasterThesisAggregate.validateStatusChange(user, nextStatus)` (line 536) is a real
guard and is close to the shape we need — it checks, in order, (1) the **deadline**
(`masterThesisDueDate`, throws if `LocalDate.now()` is past it), (2) **from→to
validity** via `validateStatusTransition(newStatus)`, which does consult
`this.status`, and (3) the **actor's role** via `checkPermission(user, nextStatus)`
against the enum's `allowedFor` set. That is deadline + transition + role in the
domain layer — exactly our three requirements.

But **it is applied inconsistently**, which is the trap to avoid. It guards exactly
one write path — the private `recordStatusChange` (line 509), which 23 workflow
methods correctly route through. Its only other caller is `shouldDisplay` (line 661),
a **UI predicate** that wraps it in try/catch to decide whether to render a button.
Meanwhile `changeStatus` (line 158) — a **public** state-mutating method — does not
call it at all, substituting an ad-hoc `isAdmin || isLegalAdmin || isStudentService`
check and skipping the deadline and from→to checks entirely. It is reachable from
`POST /admin/to-status/{thesisId}` with a client-supplied target status. So the
funnel design is sound and one sibling method defeats it.

**Full trace, with line numbers: [`guard-bypass-in-magisterski.md`](guard-bypass-in-magisterski.md).**
Read it before designing our transition guard.

Also relevant: `MasterThesisStatusChangeServiceImpl` is ~90% commented-out dead code,
and its one live method is a stub with `//TODO` branches. Do not read it as a pattern.

## Audit-trail precedent

`TrackedHistoryEntity` (`@MappedSuperclass` in common-model) offers audit-ish history
by serializing entity state to a `historyJson` element collection on
`@PrePersist`/`@PreUpdate`. **Only 6 of 106 entities use it**, and the
user-attribution code is *commented out* with `// todo: uncomment in the target
project`. **Do not rely on it for our audit-trail invariant** — it does not record an
actor as shipped, and it stores whole-state snapshots rather than structured reasons.

magisterski instead uses a dedicated `MasterThesisStatusChange` entity (timestamp,
`nextStatus`, `statusChangedBy` user, free-text `note`, `approved`), which is much
closer to what we need — but note its reason is **free text only**, which our
invariant #5 forbids.

## No i18n exists in either reference

The enum embeds hardcoded Macedonian display strings
(`"23. Студентска служба архивира и валидира."`), and there is no
`messages*.properties` and no `MessageSource` anywhere. Our i18n-keys rule is
therefore a deliberate deviation with no precedent to copy — we own the setup.

## Deployment and the service registry

`common-model/src/main/resources/registry/services.csv` is the tab-separated list of
all FINKI services with assigned ports (magisterski = 9005; allocations run
9001–9028). Deployment uses `registry/docker-compose-template.yml`, where `###` is the
service name and `90$$` the port, bound to `127.0.0.1`. **There is no
`phd`/`doktorski` entry yet** — a port must be requested/assigned before deployment.

magisterski's `.gitlab-ci.yml` runs on `main`/`dev` only: `docker build` → push to
`$CI_REGISTRY/$CI_PROJECT_PATH/$CI_PROJECT_NAME`, then deploy by `curl -X POST` to a
`$WEBHOOK_URL_DEV` / `$WEBHOOK_URL_PROD` webhook. Both Dockerfiles are the same
two-stage `./mvnw install -DskipTests` build with
`ENTRYPOINT java -jar -XX:+ExitOnOutOfMemoryError /app.jar`.

The references use **gitflow** — per common-model's README, branch from `dev`, MR back
into `dev` with the professor as reviewer, max 30 changed files per MR. We do not
adopt it; see the CI/CD Decision in `CLAUDE.md`.
