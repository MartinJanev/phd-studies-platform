# Where we are / what's next

Last updated 2026-08-03. Living doc — update as it goes stale. For the full tour see
`onboarding.md`.

## Done

**Database schema — complete.** Flyway V1–V8, the whole admissions lifecycle, each
migration article-cited, each constraint tested against a real PostgreSQL 17:

- V1 core (Call, StudyProgram, CallStudyProgram, Candidate, Application, PriorEducation)
- V2 status machine: audit trail + unbypassable DB transition guard
- V3 mentors, accredited-mentor slots, Art. 20(3) capacity
- V4 eligibility evaluation (U1–U5, three outcomes)
- V5 documents
- V6 enrollment + study contract
- V7 admission lists (anonymised, immutable)
- V8 appeals

**Java — started.**
- `eligibility/` — pure U1–U5 rule logic, no Spring/DB, 26 unit tests.
- `model/` + `repository/` — JPA entities and repositories for the V1 core tables,
  validated against the schema via `ddl-auto=validate` (Testcontainers boots a real
  Postgres, Flyway migrates, Hibernate validates the mappings).

**Skeleton:** Spring Boot 3.3.5, Java 17, `mvnw` wrapper, `SchemaConstraintsTest`
(Testcontainers) green.

## Next steps, in order

1. **Eligibility-to-persistence service.** Bridge the pure rules to the DB: read an
   application's `PriorEducation` rows + the programme thresholds, run
   `EligibilityEvaluator`, and record the result into `application_condition_result` and
   `application.eligibility_outcome`. First place the pure domain and the persistence layer
   meet. (In progress / next.)

2. **The transition-guard service, app-side.** A service that performs status changes and
   sets the `app.actor_role` / `app.actor_user` session settings the V2 trigger reads. This
   is how the app drives legal transitions; the DB still rejects illegal ones.

3. **Entities + repositories for the remaining tables** (mentors, consent, documents,
   lists, appeals, contract, dossier) — as each area's screens need them.

4. **The first Thymeleaf screens.** Server-rendered, per actor (candidate, coordinator,
   council, board). Start with конкурс setup (coordinator) or the application form
   (candidate). Establish the entity → repository → service → controller → template pattern
   the team copies.

5. **Spring Security** with roles per actor; **i18n** (Macedonian message keys).

6. **Port the interim SQL test files to JUnit + Testcontainers** (the ~100 assertions in
   `src/test/resources/db/V*_tests.sql`).

## Open, for the professor

The four questions in `open-regulatory-questions.md`. The appeal one (which of Art. 27(2)'s
two lists is appealable) is encoded as a reversible default (D1) — cheap to change, but
worth confirming before the lists/appeals UI is finalised.

## Housekeeping

- **Git remote:** being set up now (private `phd-admissions` on GitHub). Team workflow is
  feature branches + PRs into `main`.
- `CLEANUP.txt` (gitignored, project root) lists everything installed locally and how to
  remove it, if a machine needs cleaning up.
