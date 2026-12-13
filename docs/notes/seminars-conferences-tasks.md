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
- **The semester (A42.0d) comes late.** The prerequisite chain already keeps the activities in order, and the semester cannot be designed properly without the student status lifecycle (RC.15: мирување, прекин, extensions).

## A42.0d: decide these before writing the migration

This is open question **#13**; update it in `open-regulatory-questions.md` with the decision.

- **Stored or derived?** Derived from `enrolled_at` plus the academic calendar breaks as soon as a student pauses (Art. 77) or is given an extension (Art. 76(3)). Stored needs someone who advances it. Proposal: store it and keep the history.
- **Who advances it, and on what basis?** The служба (`ADMIN_OFFICE`) at the start of each semester, the coordinator, or automatically on the yearly re-enrolment? The sources don't say. Don't invent a rule (such as "advance only after N ECTS"). Record the reason instead.
- **Pauses and interruptions.** Art. 77–79 regulate мирување and прекин; design them with RC.15. Don't add statuses the Правилник does not name (the same caution as #5).
- **How strict is the activity check?** Refuse a submission whose `activity_definition.semester` differs from the student's, or only require `current_semester >= definition.semester` (allowing a later retake, A42.5d)? Proposal: `>=`. It is cheaper to tighten later than to loosen.
- **Existing students.** Who sets the starting value for students already enrolled? A one-off form for the служба, or a seed from `enrolled_at`?

## Decisions to confirm before or while building

| Affects | Question |
|---|---|
| A42.3a | One conference commission per candidate (the mentor differs per student), or one per event with the mentor added per candidate? The sources describe the composition *per presenting student*, so per candidate is the safer default |
| A42.2a | **Settled 2026-12-13:** the proposed status names were confirmed as written and are in V60 |
| A42.4a, A42.4e | Is the seminar записник the same document as the рецензија? (#24) Settle it before A42.4a |
| A42.2b, A42.2e | May a returned submission be corrected after the deadline? Today it cannot be, and stays stuck (#26) |
| A42.3c | Which council approves the seminar commission: the Совет на студиската програма (Art. 42(2), encoded) or the Стручен совет (diagram A.3)? (#9) |
| A42.1b | Does a seminar event need SCHEDULED / PUBLISHED at all, or only OPEN → CLOSED → ARCHIVED? **Encoded in V59:** a seminar may take them or go CLOSED → HELD; dropping the longer path is one DELETE of edge rows |
| A42.0d | Who advances the student's semester, how pauses and repeats are handled, and whether the activity check is "equal" or "at least" (#13) |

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
