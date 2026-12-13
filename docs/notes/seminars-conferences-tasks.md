# Seminars and annual conferences: notes behind the tasks

> **The tasks themselves now live in [`docs/TASKS.md`](../TASKS.md), section "Slice 8", in the order to build them.** That file is the single source of project state; tick boxes there. This file keeps the background the task rows point to: the ground rules, the questions to settle before some tasks, and the e-mail proposal.
>
> What to build, and why, is in [`seminars-conferences-summary.md`](seminars-conferences-summary.md).

## Ground rules for every slice 8 task

1. The status machines copy **V2**: edges are rows, and the guard reads `app.actor_*`. Do **not** copy V26's hardcoded trigger.
2. Do **not** extend V26's `student_conference_participation`. It records external conferences, which is a different concept.
3. Numbers (ECTS, pages, notice days, minutes) come from `activity_definition` and are never hardcoded.
4. A gap in the sources is **not** a new rule. If you hit one, file it in `open-regulatory-questions.md` and encode the cheapest reversible reading.
5. Every DB rule gets a constraint test in `src/test/resources/db/`. Every new controller gets a `@WebMvcTest`. Every string goes in all three `messages*` bundles.
6. **The Правилник audit applies here too** (`regulations-audit.md`). In particular RC.1: only the Совет approves a seminar commission (Art. 42(2)), not the координатор.

## Why the order in TASKS.md is what it is

- **RC.1–RC.6 come first.** They fix things the platform does wrong today, and RC.1 changes the approval rows A42.3c would otherwise copy.
- **Conferences before the seminar review loop.** КОНФ-1 (semester II) has no prerequisite and is the first activity a student meets. Once commissions exist, it runs end to end without the review loop. КОНФ-2/3 then wait on the seminars, which the prerequisite chain already enforces.

## A42.0d after V71

See [question 13](open-regulatory-questions.md#13-which-semester-is-the-student-in)
for the manual semester record, how reminders use it and the open decisions on eligibility.
Before enforcing a new submission rule, confirm the re-enrolment process with the student
office and council, then check the rule against a repeat, a return from leave and an
existing student whose semester has yet to be recorded.

## Decisions to confirm before or while building

| Affects | Question |
|---|---|
| A42.3a | One conference commission per candidate (the mentor differs per student), or one per event with the mentor added per candidate? The sources describe the composition *per presenting student*, so per candidate is the safer default. **Provisional in V73:** one commission per `activity_submission`, i.e. per candidate |
| A42.3b | **Provisional in V73:** the conference commission's Стручен совет member must be the event's school representative (diagram A.1 „датум и претставник“). Art. 42(4) only says „член на Универзитетскиот стручен совет од соодветната област“ |
| A42.3b | **Provisional in V73:** the student's mentor is `application.proposed_mentor_id`, as in V67; a co-mentor is not modelled. A mentor without an account cannot sit, so no commission can be formed (see E3) |
| A42.3b | **Provisional in V73:** a member is any active staff account. The database refuses a candidate, a `SYSTEM_ADMIN` account and a role-switching account (V10: break-glass/demo accounts; an authorization rule, not a reading of Art. 42). Whether the two other seminar members are „од потесната научна област“ is **not checked**: no field is recorded, and the screen shows a fixed reminder whenever a seminar commission has three members |
| A42.3c | **To confirm (#9):** any `SP_COUNCIL` account approves the commissions of every programme, because V36 does not scope the council, although Art. 42(2) names the programme's council. The system-wide rule is unchanged |
| A42.3c | **Provisional in V73:** the council may return a proposed seminar commission with a reason; a conference commission is assembled by `COORDINATOR` with no approval step (#9) |
| A42.3c | **Provisional in V73:** a commission is formed only for an ACCEPTED submission, and an APPROVED commission is final: replacing a member after approval is not supported |
| A42.3d | **Provisional in V73:** for a `member_only` edge, membership of the APPROVED commission replaces the programme check, and any member may take it if the edge's role matches their acting role |
| A42.5a/b | **Provisional in V74: when outcomes are recorded (the HELD reading).** PSF-43 records the outcome „on a HELD event“; PSF-44 walks the agenda and „then the event can go → HELD“. Encoded: an outcome is recorded or changed only while the event is PUBLISHED and its `held_on` has come; it is signed then and also while HELD, until ARCHIVED; once HELD it can no longer be corrected. → HELD needs every candidate on the agenda (ACCEPTED, with or without an agenda position) to have a recorded outcome; → ARCHIVED needs every record signed by all three. Both gates are asked through `conference_event_gate()`, which the lifecycle and session screens also call. Each gate is one trigger (`activity_event_agenda_done_tg`, `activity_event_minutes_signed_tg`); dropping it restores V59 |
| A42.5a | **Provisional in V74:** any member of the approved commission records or changes the outcome; all three must sign it. Diagram A.2 gives the evaluation to the раководител „заедно со“ the school's member and the mentor. The same member_only edges govern recording and signing, so narrowing who records needs its own rule, not a deleted edge |
| A42.5a | **Provisional in V74:** a candidate who did not present is recorded as NOT_PASSED with a note. D12 requires the public presentation for the credits; no separate „absent“ outcome is sourced |
| A42.5a | **Provisional in V74:** a change of the outcome **or of its note** before it is final clears every signature and makes a new version of the record (a signature attests the whole record, note included, as A42.4a does for a new seminar upload); a change of whitespace only is not a change; once the commission has recorded an outcome, the student can no longer withdraw |
| A42.5d | A retake is any later OPEN event of the same activity, with no limit on attempts (#11). „Later“ is not checked by date: the failed event is HELD by then, and V60 allows one live submission per student and event |
| A42.2a | **Settled 2026-12-13:** the proposed status names were confirmed as written and are in V60 |
| A42.4e | Is the seminar записник the same document as the рецензија? (A42.0b) |
| A42.3c | Which council approves the seminar commission: the Совет на студиската програма (Art. 42(2), encoded) or the Стручен совет (diagram A.3)? (#9) |
| A42.1b | Does a seminar event need SCHEDULED / PUBLISHED at all, or only OPEN → CLOSED → ARCHIVED? **Encoded in V59:** a seminar may take them or go CLOSED → HELD; dropping the longer path is one DELETE of edge rows |
| A42.0d | Who advances the student's semester, how pauses and repeats are handled, and whether the activity check is "equal" or "at least" (#13) |

## Known limitations of A42.3 (V73)

Known gaps, not defects. None is built here; each names the task or decision it waits on.

- **Members do not see the commissions they sit on.** `/commissions` is open to `MENTOR`, `COORDINATOR` and `SP_COUNCIL`. A `DOCTORAL_BOARD` member (the school's representative) cannot open it, and a mentor sees only their own students' commissions. A member's own view belongs to the review and session screens (A42.4, A42.5b). **Since V74** a conference member, the school's representative included, works from `/commissions/sessions`; the seminar view is still A42.4's.
- **No `member_only` edge exists yet.** V73's guard is ready, but the review and outcome edges are seeded by A42.4/A42.5. Each one needs a row per role that may take it, because the member must act in the edge's role. **Since V74** the conference outcome edges exist; the seminar review edges are still A42.4's.
- **One person, two accounts.** A MENTOR account holds no other role (V11), so a professor who is also a coordinator or council member has two accounts. `commission_member_uq` is per account, so the same person could fill two seats of a seminar commission. A conference commission cannot, because its three seats need three different roles. The fix needs a person identity across accounts, which the schema does not have.
- **Membership is checked when a member is added.** An account deactivated afterwards stays on the commission and is not rechecked at proposal or approval.
- **An approved commission is final.** A later change of the student's mentor or the event's school representative is not reflected, and a member cannot be replaced (provisional, above).
- **A refused POST on `/commissions` redirects with an error message** rather than answering 403. The service refuses before anything changes; only the URL rule answers 403.
- **Migration order.** `V72__cross_programme_review.sql` is on the `email-notifications` branch. Flyway does not run migrations out of order, so a database that applies V73 before V72 fails validation when V72 arrives. To be coordinated before V73 is merged.

## Known limitations of A42.5 (V74)

Known gaps, not defects.

- **The session needs its date to have come.** `held_on` must be in the past, and PUBLISHED needs it at least `notice_days_min` ahead (V70). The demo cannot reach a session without moving time; the tests move `held_on` with the triggers off.
- **A candidate without an approved commission blocks → HELD.** No outcome can be recorded without one (for example a mentor with no account, E3). The ways out are forming the commission, or the student's withdrawal before an outcome is recorded. There is no organiser override.
- **The записник is a printed page.** It is rendered only from the persisted outcome and signatures and printed by the browser; no PDF is stored, and a signature is the member's authenticated action (compare #18). It is the first printable document in the project; its print CSS is in `app.css` for A42.2f and A42.4e to reuse.
- **Filed to the досие, partly.** The student reaches their записник from `/my/activities`, and members and organisers from the session. The staff досие page (`/students/**`) and `ADMIN_OFFICE` get it with A42.6b.
- **The индекс signature (#10) is not a step**, and no e-mail is sent on an outcome (E5).
- **Members of several commissions.** A member sees and signs only the candidates whose commission they sit on; the school's representative and the coordinator sit on all of an event's commissions, a mentor on their own students' only.
- **No correction after → HELD.** Recording closes at → HELD (provisional, above). If a recorded outcome turns out wrong, or a member never signs, nothing in the application undoes it and → ARCHIVED stays blocked; the way out is a data correction outside the application.
- **The записник is frozen only in its signatures.** Each signature stores the record version, outcome, acting role, seat (MENTOR / SCHOOL / HEAD) and name at signing, so a later change of the mentor, the representative or an account does not rewrite who signed. The heading (venue, date, student's name and index number) and an unsigned member's name and seat are still read live.
- **Concurrency.** Recording and signing lock in one order: the outcome record, then the submission, then the event (`FOR SHARE`); a withdrawal or an event step waits on those locks. Each signature names the record version it attests; a signature or a change made on a version changed meanwhile is refused (`session.error.stale`) rather than applied, and the final transition re-reads the record under a lock. Covered by the two-connection tests in `ConferenceSessionServiceTest`. A hand-written SQL `UPDATE` of a submission straight to PASSED / NOT_PASSED takes the submission before the record, the opposite order; two such transactions can deadlock, and PostgreSQL then aborts one. The data stays consistent and the application never takes that path.
- **An accepted candidate without an agenda position** (data written outside the intake) is listed last on the session screen with a hint, is still evaluated, and still blocks → HELD. No constraint requires the position, because V73's tests and `CommissionServiceTest` accept a conference submission without one.
- **The audit table follows the project's convention.** `conference_outcome_change` is written only by triggers, like the other `*_status_change` tables, but is not protected against direct `UPDATE` / `DELETE` by a database owner. Making audit tables append-only is a project-wide decision, not V74's.
- **The student's copy omits the history.** A student opens their записник only once it is final, and without the internal history (staff accounts, cleared signatures).
- **Migration order.** As for V73: V72 is on `email-notifications`, so V72/V73/V74 must be ordered before merging.

### Hand-off: a behaviour change in `startDraft` (A42.5d)

`ActivitySubmissionService.startDraft` now checks every attempt of the obligation, not only the current one. It refuses a new пријава when any attempt is PASSED (`activities.my.error.alreadyPassed`), or when any attempt is past DRAFT and still in play (`constraint.activity_submission_one_obligation_uq`). Before, the second case was refused only by V66's index at submission; now it is refused when the draft is started. A second DRAFT is still allowed, as before. On `/my/activities` the PASSED attempt stands for the obligation even beside a newer draft, so completion and ECTS never depend on one, and "retake" is judged on the whole history: a withdrawn retake is still followed by a retake.

## E-mail notifications: proposal to discuss with the team

> **Not agreed yet.** Diagram A.1 says the announcement *„се праќа по имејл до сите студенти (и нивните ментори)“* and must contain the deadline, so we need a decision on whether, when and how. Nothing for mail exists today: no `spring-boot-starter-mail`, no SMTP settings, no `@Scheduled` / `@Async` / event listeners. The tasks are A42.8a–f in `TASKS.md`; none starts before E1–E6 are settled.

### The proposal in short

- **A database outbox, sent by a background job.** A service writes a `notification_outbox` row **in the same transaction** as the status change. A `@Scheduled` dispatcher sends PENDING rows later, using `FOR UPDATE SKIP LOCKED` and retrying with backoff. A rollback therefore sends nothing, and a mail-server outage does not block the business action. This is the same "follows the transaction" rule `DocumentStorage` already has.
- **A `Mailer` interface with `LoggingMailer` (dev / tests) and `SmtpMailer`,** chosen by a property the way `phd.documents.storage` is. **Mailpit** in Docker for local testing.
- **Recipients are always `app_user`, and the address is `app_user.email`.** It is `NOT NULL` (V9), and every recipient (student, mentor, commission member, coordinator) needs an account for slice 8 anyway. We never e-mail `candidate`, `mentor` or `professor` rows directly. The address is copied into the outbox row **when the mail is sent**.
- **The in-app notice stays the always-on channel.** E-mail is in addition to it, never instead of it.

### Points to settle in the discussion

| # | Question | Why it matters |
|---|---|---|
| E1 | **Do we build e-mail in slice 8 at all, or keep the banner and do e-mail later?** | It is new infrastructure (scheduler, SMTP, templates), larger than any single A42 task |
| E2 | **Is `app_user.email` the one contact address?** Today the same address is stored twice: `candidate.email` / `mentor.email` / `professor.email` **and** `app_user.email`. They are copied once (`RegistrationServiceImpl`, `DevDataSeeder`) and never kept in sync | If a screen edits one copy, mail goes to a stale address. We need the rule written down, and any edit screen must update both |
| E3 | **What about mentors or professors without an account?** `app_user.mentor_id` is optional from the mentor's side (V11), and most `professor` rows (V22) have no login | Proposal: no account means no e-mail, and the coordinator's screen flags it. Such a mentor cannot sign as a commission member either |
| E4 | **One role per account, so one person can have two accounts** (for example mentor + coordinator), possibly with the same address | Remove duplicates by `lower(email)` when sending to a group, so nobody gets the same mail twice |
| E5 | **Which events send mail?** From the sources: event OPEN (students **and mentors**, with the deadline, diagram A.1) and submission returned with a reason (A.1). Proposed extras: changes requested (A.3), commission appointed, agenda published, outcome recorded (A.2) | Only the first two come from the sources. Proposal: each template has its own on/off switch |
| E6 | **Whose SMTP account and sender address?** | FINKI has to provide the relay and the `from` address. This is outside our control |
| E7 | **Privacy.** These are real students' addresses | Proposal: keep the address only on the sent row, never log message bodies, and add a retention period for old outbox rows |
| E8 | **CAS later.** V9 expects staff to log in through CAS | The address would then come from CAS at first login. The outbox does not change, but someone has to own filling in `app_user.email` |
