# Open regulatory questions

Ambiguities found while reading `docs/sources/regulations.pdf` (Правилник, Универзитетски
гласник бр. 530, 31.12.2020) against `docs/sources/professor-spec.pdf`. The rule is to ask
rather than invent, so each is recorded here with the reading currently encoded in the
schema, and what breaks if that reading is wrong.

Status: **none of these are answered.** Where the schema had to assume something to
exist at all, the assumption is marked and is cheap to reverse.

---

## 1. Is there exactly one конкурс per academic year?

**Encoded:** `UNIQUE (academic_year)` on `call` (V1__initial_schema.sql).

**Why:** Art. 20(1) describes a single конкурс published by UKIM, and Art. 20(4) ties
it to one teaching start. The plain reading is one per year.

**Risk:** if a supplementary конкурс can be issued for unfilled places (a common
practice — втор уписен рок), the constraint is simply wrong and blocks a legal act.
The Правилник does not mention one either way.

**If wrong:** drop the unique constraint, add a `round`/`sequence_no` column and make it
`UNIQUE (academic_year, round)`. One migration, no data loss.

---

## 2. Which list can be appealed?

**Encoded:** ⚠️ **Reading A, and it is now a database constraint.**
`V8__appeals.sql` has
`CONSTRAINT appeal_preliminary_status_ck CHECK (preliminary_status IN
('PRELIMINARY_REJECTED', 'INELIGIBLE'))`, so only a rejected or ineligible candidate may
appeal. A candidate who was *admitted* but ranked below a rival **cannot** file one.

This was chosen as the natural grievance reading, not because the question is answered —
it still isn't. It is flagged here because the assumption is no longer free: changing it
means a migration altering that CHECK, plus the D1 edge rows in `allowed_transition`.

Art. 28(1): *"Кандидатите имаат право на приговор на **листата** од член 27, став 2"* —
singular "листата". But Art. 27(2) defines **two** lists:

1. прелиминарната листа на примени кандидати, and
2. листата на кандидати кои не ги исполнуваат условите и критериумите.

So the singular reference is ambiguous. Reading A: appeal only the ineligibility list
(the natural grievance). Reading B: appeal either — a candidate admitted but ranked
below a rival may also want to contest.

**Why it matters:** it decides whether `Appeal` attaches to any application or only to
one with an ineligible/rejected preliminary outcome, and therefore whether that is a
database constraint or not.

**Note:** Art. 28(3) makes the совет's decision конечна, so this cannot be corrected on
appeal later — worth getting right before building.

---

## 3. What does "верзионирање на конкурсот" mean?

**Encoded:** a `version` integer on `call` for optimistic locking (Hibernate
`@Version`) — concurrent-edit safety only.

**Also encoded since TX.6 (V33) — two assumptions, on opposite sides of the question:**

- *The рокови of a published конкурс never change.* `call_deadlines_draft_only_tg` refuses
  it for every writer, `SYSTEM_ADMIN` included, with no override. Editable only while
  `DRAFT`.
- *The text of a published конкурс may be corrected by `SYSTEM_ADMIN`*, at `/admin/calls`:
  назив (both languages), организатор/единица, критериуми за селекција, други елементи.
  Each changed field writes a `call_correction` row holding the superseded text, the actor
  and the конкурс's status at the time, so the wording a candidate applied under stays
  recoverable. The coordinator's own screen remains `DRAFT`-only.

  This is the part that guesses. It treats a correction as a typo fix, not an amendment —
  but nothing stops an administrator rewriting the критериуми за селекција of a конкурс
  candidates have already applied to, and the system cannot tell the two apart. If the
  answer below is "yes, the published version binds", this should become `DRAFT`-only too
  (one `if` in `AdminServiceImpl.correctCall`), or the критериуми should be excluded.

**Why unclear:** the spec says *"Системот треба да поддржи верзионирање на конкурсот со
следните статуси: draft, published, active, closed, archived"*, which reads as though
the statuses *are* the versioning. But the project conventions list the lifecycle and versioning as
separate properties.

**The real question:** must a superseded **published** конкурс be retained as a distinct,
retrievable document? A конкурс is a legal act that candidates rely on; if it is amended
after publication, the version a candidate applied under is arguably the one that binds
them. If so, `version` is not a lock counter but a full temporal table, and the current
column is the wrong mechanism entirely.

---

## 4. раководител vs координатор — one role or two?

**Encoded since TX.9 (V36): a link, but not an answer.** `app_user_study_program` binds an
account to the study programmes it may act on, and `actor_role.programme_scoped` says which
roles are bound at all — today `COORDINATOR` only. A координатор signs as `HEAD`, reviews and
ranks **only on the assigned programmes**; with none assigned, on nothing.

This deliberately does **not** decide the question below. The link is many-to-many and holds
accounts, not offices: if раководител and координатор are one person, they are one row; if
they are two, both are rows and `SignatoryRole.forActor` is still the one place that says
which of them stands behind `HEAD`. Nothing here would need to be undone either way.

Four assumptions ride on it, all reversible:

- *Many-to-many.* Neither source says a programme has exactly one, or that a person has
  exactly one programme. If it is one-to-one, add a `UNIQUE` on each column.
- *Deny by default, no backfill.* An unassigned координатор can do nothing. The alternative —
  every existing coordinator inherits every programme — would have kept the defect as data.
- *The совет is not scoped.* By name it is per programme too, but one account stands in for
  every совет. Scoping it is `UPDATE actor_role SET programme_scoped = TRUE WHERE code =
  'SP_COUNCIL'` plus assignments, once those accounts exist.
- *The demo account (`can_act_as_any_role`, V10) is exempt.*

**The conflict:**

- Art. 32(2): the договор за студирање is signed by *"раководителот на студиската
  програма"*.
- The professor's spec lists the actor as *"Координатор на студиска програма"*.
- The glossary in [`conventions.md`](conventions.md) maps координатор → `Coordinator` and has **no entry** for
  раководител.
- FINKI's site names a **Раководител** per programme (Информатика — проф. д-р Билјана
  Тојтовска Рибарски; Компјутерски науки и инженерство — проф. д-р Слободан Калајџиски).

The conventions forbid inventing translations, and раководител is not in the glossary. If the
two words denote the same person, the glossary needs the synonym recorded. If they are
distinct roles (a coordinator who runs admissions vs. a head who signs contracts), then
`StudyProgram` needs two references and the authorization model needs both.

**Narrowed 2026-12-08 (RC.1, V39).** Whichever answer holds, the Правилник gives the
раководител no power to decide in the совет's place: Art. 13–14 have them convene the совет
and sign its acts. So the academic check, the прелиминарни листи and the приговор went back
to `SP_COUNCIL` alone. The координатор keeps конкурс setup, saving an assessment, T18
(withdrawal) and the `HEAD` signature on the договор. ⚖️ This departs from the professor's
spec, which names the координатор for the check in one place; tell the professor when this
is merged.

---

## 5. What happens to the студентско досие when an enrollment is reversed?

**Status: decided by the project owner on 2026-12-07 — reading A, with an explicit undo.
Not confirmed against the Правилник; the professor may still overrule it.**

**What is encoded (V34, TX.8).** An application cannot leave `ENROLLED` while it has a
досие (`application_enrollment_reversal_tg`, no override). A mistaken enrollment is undone
by one action, `AdminService.undoEnrollment`, on `/admin/applications` and so
`SYSTEM_ADMIN`-only: it removes the досие and returns the application to `FINAL_ACCEPTED`
in one transaction, requires a reason, and writes the removed матичен број and the reason
into the audit note of that transition. The договор and its signatures are kept. It is
refused once the student has годишни извештаи, which would otherwise be deleted with the
досие.

**What this deliberately is not.** A student who really enrolled and later leaves has not
been un-enrolled. Their application stays `ENROLLED`; what changes is their status as a
student — мирување (Art. 77–78), прекин (Art. 79), престанок (Art. 86) — on
`doctoral_student.academic_status`, with nothing deleted. That is **RC.15**, and it is why
reading C below was not chosen *here*: it answers that question, not this one.

**The same reading, applied to the rest of the family (V38, TX.10).** The reverse direction
and the second pair are closed the same way — refused, with an explicit undo:

- An application cannot be `ENROLLED` without a досие, and a досие cannot be deleted from
  under an `ENROLLED` application; both are checked when the transaction commits.
- `application.eligibility_outcome` — the совет's decision at the academic gate (Art. 23) —
  is written only at the gate and must agree with the status at commit: none before or at
  the gate, an eligible outcome behind `ELIGIBLE`/`RANKED`, never an eligible outcome behind
  `INELIGIBLE`. The decision is withdrawn by one action,
  `AdminService.reopenAcademicReview` (`SYSTEM_ADMIN`, reason required), which returns the
  application to `UNDER_ACADEMIC_REVIEW` and records the withdrawn outcome in the audit note.

**Still an assumption.** The Правилник describes neither the совет taking a decision back
nor an administrator doing it for them. That a system administrator may reopen the review
at all is ours; if the professor says only the совет may, the action moves to `/council`
and V38 does not change.

The original analysis is kept below.

Found by clicking, 2026-09-01. `SYSTEM_ADMIN` moved an application `ENROLLED →
FINAL_ACCEPTED` through the administrative override (V10, fully audited). The
`doctoral_student` row survived it, because V6's guard 3
(`enforce_dossier_for_enrolled`) checks the status **only at INSERT** and nothing
re-checks it afterwards. The result is a матичен број belonging to an application that is
not enrolled:

```
application 5 | FINAL_ACCEPTED |  doctoral_student 123456789101
```

**Why this is a regulatory question and not just a bug.** Art. 32 describes запишување as
something that happens — the договор is signed "при запишувањето" — and the Правилник
nowhere contemplates *un*-enrolling someone. So there is no article to cite for what the
досие should then do, and three readings are all defensible:

- **A — the transition is refused while a досие exists.** Enrollment is undone by removing
  the досие first, explicitly. Closest to Art. 32's one-way reading, and the cheapest to
  enforce (one trigger).
- **B — the досие is removed with it,** by cascade or by the same audited action.
  Convenient, but it destroys a матичен број, which is an identifier that may already have
  been issued to the student and used elsewhere.
- **C — the досие is kept and marked inactive.** `doctoral_student.academic_status` already
  exists and its CHECK currently permits exactly one value (`ENROLLED_DOCTORAL`), so this
  reading is the one the schema half-anticipates — but adding a second value is asserting an
  academic status the Правилник does not name.

**What breaks if we guess wrong.** B is irreversible; C invents a status; A blocks a
correction the администрација may legitimately need. That is why nothing is encoded yet.

**What is guarded meanwhile.** `EnrollmentServiceImpl.withdrawSignature` treats *either* an
`ENROLLED` status *or* an existing досие as "enrollment confirmed", so the Art. 32(2)
signatures behind a matriculated student cannot be edited even in this inconsistent state.
That was a containment until V34; it stays as a second check. Filed as **TX.8** in `TASKS.md`.

---

## 6. May a draft конкурс be discarded, and if so how?

**Status: open. Encoded reading: deleted outright (V20), with the alternative one migration away.**

V15 raised this and left it: its lifecycle trigger encodes exactly four forward steps, so
`DRAFT → ARCHIVED` is illegal and a конкурс created by mistake could not be got rid of at
all. Its header says so in terms — *"abandoning a draft конкурс without publishing it is
currently impossible ... If the professor confirms a draft may be discarded, that is one
extra pair in the CASE below."*

**Art. 20 describes creating and publishing a конкурс and says nothing about abandoning one**,
so neither route is written down. Two readings:

- **A — delete it (encoded in V20).** A draft is a working document; nobody has seen it, no
  candidature can exist against it (V1's submission guard refuses anything but PUBLISHED or
  ACTIVE), and nothing cites it. Deleting leaves no trace because there is no history to
  keep.
- **B — allow `DRAFT → ARCHIVED`.** Keeps every конкурс row ever created. But ARCHIVED is a
  stage of a конкурс that *ran*: parking never-published drafts there puts phantom конкурси
  into archive listings, and into `UNIQUE (academic_year)` — so a mistyped draft for
  2027/2028 would block the real one forever unless the uniqueness rule changed too.

**What breaks if A is wrong:** a конкурс that someone did want a record of is gone, and the
audit trail never mentions it — deletion writes no `application_status_change` row because no
application existed. If the professor wants that record, B is one `INSERT` into V15's CASE
plus dropping V20's trigger.

**Ask, because it is cheap now and expensive later:** does the faculty want a register of
конкурси that were drafted and abandoned?

---

## 7. May a конкурс's lifecycle step be reversed?

**Status: open. Encoded reading since TX.11 (V51): C — two steps back, by audited override
only. An assumption taken to close TX.11, not an answer; the professor may still overrule it.**

**What is encoded (V51, TX.11).**

- `ARCHIVED → CLOSED` and `CLOSED → ACTIVE` may be taken back, one step at a time. Nothing
  ever returns to `PUBLISHED` or `DRAFT`: a published конкурс is a public act candidates
  relied on, the same line V20 (deletion) and V33 (the рокови) draw.
- A step back is an override: `app.admin_override = 'true'` (V7's hatch), a named actor and a
  reason, or `call_lifecycle_tg` refuses it, for every writer. The only code path is
  `CallService.stepBack`, reached as `SYSTEM_ADMIN` from `/admin/calls` ("Врати еден чекор
  назад"), reason required.
- `call` now has its history: `call_status_change` records every step, forward and back,
  with the actor and — required for a step back, by `call_status_change_reason_ck` — the
  reason. A forward step in plain SQL is recorded against the database session user rather
  than refused, so the hand-run fixtures keep working.
- Reopening `CLOSED → ACTIVE` does not reopen submissions behind the deadline: V27's
  submission window and V33's frozen рокови still apply.

**If the answer is different.** "Never" (A): drop the second branch of
`enforce_call_lifecycle` in a new migration and the button goes with it; the history stays
useful either way. "Any step back, by override" (B): widen the pairs there, in
`call_status_change_reason_ck` and in `CallServiceImpl.STEP_BACK`.

The original analysis is kept below.

V15's trigger encodes the lifecycle as exactly four forward steps and refuses everything
else, including every step backwards. Its header flags this as an assumption: *"no skips and
no reversals."* Unlike V7's published-list immutability, it carries **no
`app.admin_override` hatch**, so there is no sanctioned way back at all — not through the
app, not through a plain `UPDATE`. Reversing one requires disabling the trigger.

**Found in use, 2026-09-03.** A конкурс was archived by mistake minutes after being created,
with two programmes and no applications. Nothing depended on it, nothing was at stake, and
undoing it still needed `ALTER TABLE call DISABLE TRIGGER`. That is a large hammer for a
misclick, and reaching for it routinely would hollow out the guard entirely.

**What the Правилник says: nothing.** Art. 20 describes publishing a конкурс; Art. 30 puts
the рокови in it. Neither describes withdrawing, reopening or un-archiving one. So the
one-way rule is our reading, not the law's.

The readings, in increasing order of how much they give up:

- **A — keep it absolute (encoded).** Simple, and a published конкурс genuinely should not
  become unpublished: candidates have relied on its рокови. But it makes every step a cliff,
  including the two that carry no public weight at all (`ACTIVE → CLOSED`, `CLOSED →
  ARCHIVED`, both after applications have closed).
- **B — an audited override, like V7's.** `SET LOCAL app.admin_override = 'true'` plus a
  recorded actor and reason. Fits the pattern the schema already uses for the конечна листа,
  which is the *more* consequential artefact of the two.
- **C — reversible only where nothing was published to the world.** `ARCHIVED → CLOSED` and
  `CLOSED → ACTIVE` allowed; anything touching `PUBLISHED` never. Narrow, but needs a rule
  about what "published to the world" means once the website integration exists.

**What breaks under A, concretely:** an archived конкурс cannot be corrected, and there is no
audit trail of the correction when someone inevitably does it by hand — as happened here.
Note the audit gap: `call` has no status-change history at all, unlike `application`. Under
B or C that history becomes necessary, which is a second migration.

**Ask alongside [#6](#6-may-a-draft-конкурс-be-discarded-and-if-so-how):** both are the same
question wearing different clothes — what may be undone, and by whom, once a конкурс exists.

---

## 8. May a submitted application be returned to DRAFT?

**Status: open. Encoded reading: no — the administrative override refuses it.**

The `SYSTEM_ADMIN` force-status tool used to offer `DRAFT` and then always failed: it cleared
the шифра to satisfy V1's shape constraint (a DRAFT has none), and V1's write-once trigger
refused, because Art. 26(3) and Art. 29(2) publish the lists under that шифра. Since
`AdminServiceImpl.forceStatus` refuses `DRAFT` outright and the screen no longer offers it.

**What the Правилник says: nothing direct.** Art. 26(3) makes the шифра the identity on the
published lists; nothing describes un-submitting a кандидатура.

- **A — never (encoded).** Consistent with the шифра being write-once.
- **B — only before the шифра appears on any list.** Would need the code-immutability trigger
  to honour `app.admin_override` and a check that no `admission_list_entry` exists.

**What breaks under A:** a candidate who submitted by mistake cannot be given their draft
back; the remedy is `WITHDRAWN` and a fresh application.

---

> **#9–#13 belong to the Art. 42 module** (докторски семинари и годишни конференции), and so do
> #24–#27 further down.
> Sources: `docs/sources/seminars-conferences.md` (the docx and the three diagrams as text)
> and Art. 42 in `regulations.pdf`.

## 9. Who forms the seminar commission?

**Status: open. Encoded reading: both — proposed by the mentor *or* the совет, approved by
the совет.**

- **Art. 42(2):** the тричлена комисија is *„определена од советот на студиската
  програма“*.
- **Docx Y2-S3-04 / Y3-S5-04:** the Совет на студиската програма forms it.
- **Diagram A.3:** the **ментор** forms it, and *„советот на докторските студии треба да ја
  одобри“*. Which council that is (the study programme's, or the Стручен совет) is not
  said.

**Encoded (V77, A42.3c) — PROVISIONAL, not confirmed by the team or the professor:**

- `MENTOR` (the student's own mentor) and `SP_COUNCIL` may propose a seminar commission;
  **only `SP_COUNCIL`** approves it. This follows Art. 42(2) and the PSF-40 ticket
  (`COORDINATOR` lost the совет's powers in RC.1). Which council diagram A.3 means is still open.
- *Provisional:* the council may return a proposal to DRAFT with a reason. No source describes
  a refusal of a proposed commission.
- *Provisional:* a **conference** commission has no approval step. `COORDINATOR` assembles it
  (DRAFT → APPROVED) once the school has named its representative, because Art. 42(4)
  prescribes the composition and names no approving body. `SP_COUNCIL` has no conference edge.
- Approval moves the seminar submission ACCEPTED → UNDER_REVIEW (PSF-40).
- **To confirm: the council's scope.** Art. 42(2) names *„советот **на студиската
  програма**“*, but `SP_COUNCIL` is not programme-scoped: V36 scopes `COORDINATOR` only. So
  **any `SP_COUNCIL` account proposes, returns and approves the commissions of every programme**,
  and `/commissions` shows it every programme's commissions. This is the existing system-wide
  rule, not something V77 adds. V60's header ("COORDINATOR and SP_COUNCIL only on their
  programmes") states the intent, not what V36 does. V77 leaves the rule unchanged. Binding the
  council to its programme is `UPDATE actor_role SET programme_scoped = TRUE WHERE code =
  'SP_COUNCIL'` plus `app_user_study_program` rows for every council account. It changes every
  V36 guard, so it is a team decision, not an A42.3 one. `CommissionServiceTest` pins the
  current behaviour so that a change has to be deliberate.

Same pattern as the coordinator / council ambiguity: rows in `commission_allowed_transition`,
cheap to delete. The other provisional A42.3 assumptions are listed in
`seminars-conferences-tasks.md` (Decisions to confirm).

**What breaks if wrong:** if approval belongs to the Стручен совет (`DOCTORAL_BOARD`), the
approval rows need one `INSERT`/`DELETE`; no code changes.

## 10. Is the signature in the индекс a real step?

**Status: open. Encoded reading: no step. A `PASSED` submission credits the ECTS.**

The docx lists *„Потпис во индекс од раководителот“* as condition C7 and marks it itself:
*„(???) — ова досега не сме го правеле!!!!“*. Art. 42 does not mention the индекс; it
requires the рецензија (seminars) and the записник (conferences) to be in the досие.

**What breaks if wrong:** one more status after `PASSED`, signed by the `COORDINATOR`
(the раководител, see #4). That is an additive migration.

## 11. What happens after a negative review or a failed presentation?

**Status: open. Encoded reading: seminars loop on comments; a `NOT_PASSED` conference may
be retaken at a later event.**

Art. 42 gives the commission the валоризација but no scale, no negative outcome and no
resubmission procedure. The docx says so explicitly (D5, D10: *„понатамошната постапка
треба да се утврди со надлежен акт или одлука“*).

- **Seminars (diagram A.3):** commission comments → student corrects → resubmits. There is
  no terminal "failed" state.
- **Conferences (diagram A.2):** the записник records ОСВОЕНИ or НЕОСВОЕНИ ЕКТС. A
  `NOT_PASSED` student may submit to a later event of the same activity. A partial `UNIQUE`
  on `PASSED` allows one pass and any number of attempts.

**What breaks if wrong:** if a failed attempt must be final, or limited in number, that
becomes a trigger on `activity_submission`.

**Encoded (V78, A42.5) — PROVISIONAL.** The commission records ОСВОЕНИ (`PASSED`) or НЕОСВОЕНИ
(`NOT_PASSED`) ЕКТС; all three members sign; the third signature makes it final. A failed
attempt keeps its outcome, signatures and history, and the student applies to a later event of
the same activity, with no limit on attempts. One pass per student and activity is enforced twice:
by V66's `activity_submission_one_obligation_uq` and by V78's own `activity_submission_one_pass_uq`.
A candidate who did not present is recorded as `NOT_PASSED` with a note. The other A42.5 readings
(when outcomes are recorded, who records, the HELD and ARCHIVED gates) are listed in
`seminars-conferences-tasks.md`, "Decisions to confirm".

## 12. Is „школа за докторски студии“ the Стручен совет?

**Status: open. Encoded reading: yes — `DOCTORAL_BOARD`.**

Diagram A.1 sends the O12 list to *„школата за докторски студии на УКИМ“*, which returns a
date and a претставник. Art. 42(4) puts *„член на Стручниот совет за докторски студии“* on
the conference commission, and Art. 42(3)/(4) also name the *Универзитетска школа за
докторски студии* as the organiser. The sources use both names for what may be one body.

**What breaks if wrong:** the school's representative would need an actor of its own. The
commission composition check (one `DOCTORAL_BOARD` member) is the only place that depends
on it.

## 13. Which semester is the student in?

**Open decisions.** Confirm who records re-enrolment and whether the semester should
block a submission. Art. 42 places seminars in III and V and conferences in II, IV and VI.

**Current behaviour (V71, V76).** Every enrolled student has a semester. A new student starts
in I. Students enrolled before V71 had none; V76 calculated it once (decided by the project
owner, 2026-12-13): one semester for every six full months since the start of teaching, less
time in мирување or прекин, at most VI. That is an estimate, marked as calculated in the
history, and staff correct it where a semester was not enrolled. Only a status that ended
before V76 may have none. Staff with status-management access to the programme can record
or correct an active student's semester with a reason. Each change records the actor and
time. The year follows from the semester. Holds, interruptions and extensions never advance
the semester automatically.

**Reminders and eligibility.** Home reminders include open, unfinished obligations up to the
recorded semester, keeping retakes visible. A submission already made stays visible for its event.
Submission itself still uses the existing prerequisite checks. Decide whether to require an
exact semester match or allow later terms, including how to handle repeats and older files,
before adding a rejection rule.

## 14. Who writes the yearly report, and who receives it?

**Status: half settled. The mentor's report is modelled (V54, TX.21); whether the student's
report (V26) stays, and who decides on it, is open. Encoded reading (V74, RC.7): the student
writes it, the mentor approves it, the совет на студиската програма decides.**

The only yearly report in the Правилник is the mentor's. Art. 47(1) lists among the mentor's
duties (this note first said Art. 45, which is who may be a mentor): *„поднесува, најмалку еднаш во годината, писмен извештај до соодветниот совет на
студиската програма, во кој се вреднува успешноста на студентот во неговата работа“*. So
the regulation's report is **authored by the mentor** and **addressed to the совет**.

V26 (slice 7) models a different document: a progress report the **student** writes, which
the mentor reviews first and the **координатор** approves or sends back. Neither the student
as author nor the coordinator as approver appears in Art. 47(1). V26's header cites no article,
and its workflow may come from faculty practice rather than from the Правилник.

**What breaks if wrong:**
- If Art. 47(1) is the whole requirement, the mentor's report to the совет is not modelled at
  all, and V26's coordinator approval has no legal basis.
- If V26 is a faculty practice on top of Art. 47(1), both documents should exist and the
  mentor's report was still missing.

Either way it is the mentor's Art. 47(1) report that was missing — **V54 adds it** as its own
table (`mentor_report`): the mentor writes, the совет receives, nobody approves; whether V26 stays is the
open part. Applied migrations are not edited, so the citation lands in V26's successor, not
in V26.

**What V74 (RC.7) does in the meantime.** It keeps the student's report and moves its final
decision from the координатор, whom the Правилник does not know, to the совет. The nearest
pattern in the Правилник is Art. 41(3), for the mobility report: *„подготвен од студентот и
одобрен од менторот […] и усвоен од Советот за докторски студии“*, which Art. 11 lists among
the powers of the совет на студиската програма. It is an analogy, not a rule about this report.
The координатор still reads the reports of their programmes.

**To ask the professor:**
1. Does the student's yearly report stay, beside the mentor's Art. 47(1) report?
2. If it stays, does the совет decide on it, or is it only input for the mentor's report?
3. May the координатор decide instead, as before V74?

**If the answer differs:** 3 is one `UPDATE` on `annual_report_allowed_transition`, given in
V74's header, with no code change (`ProgrammeScopeProgressTest` runs it). "Only input" means
deleting the совет's two edges and making `SUPERVISOR_APPROVED` the last state. "It goes" means
hiding slice 7's screens; the reports already written stay.

## 16. May a конкурс be closed before its рок за пријавување?

**Status: open. Encoded reading (V40): yes. Nothing ties closing (V15's ACTIVE → CLOSED)
to `submission_deadline`.**

Art. 26(1) forms the прелиминарна листа *„по завршувањето на Конкурсот“*. V40 reads
„завршување“ as the конкурс's CLOSED status: once closed, no submission is accepted (V27),
so a list formed then cannot miss a candidate. Art. 30 puts the рок за пријавување on the
конкурс, and candidates plan by it.

**What breaks if wrong:** a конкурс closed early would cut off candidates who are still
inside the published рок. The fix is one more check in V15's lifecycle trigger: refuse
ACTIVE → CLOSED while `now() <= submission_deadline`. It was not added because the live
demo applies and forms lists on the same конкурс within minutes. That check belongs in V15's
successor, together with a way for the demo to move time.

## 17. Does the generic elective count towards „минимум 3 различни наставници“?

**Status: open. Encoded reading (V25, unchanged by V41): yes.**

The elaborate's rule 1 asks for *„минимум 3 (тројца) различни наставници на изборните
предмети“*; its rule 2 limits a teacher to *„најмногу 2 изборни **стручни** предмети“*. Art.
38(3) of the Правилник leaves the generic courses out of the per-teacher limit, so V41
narrowed rule 2 to the advanced (KNI, INF) courses. Rule 1 does not say „стручни“, and the
generic elective is an изборен предмет, so it still counts there.

**What breaks if wrong:** if rule 1 also means the стручни only, a selection whose third
teacher teaches only the generic course is signed when it should not be. The fix is one
word in `SelectionRules.evaluate` (count `isAdvanced()` towards `distinct`) and the same
`catalogue IN ('KNI','INF')` in `sce_min_distinct_teachers_on_sign()`, in a new migration.

## 18. Must the mentor's signed consent be attached?

**Status: open. Encoded reading (V3, V43): no. `mentor_consent.document_ref` is optional.**

Art. 31 says the mentor *„потпишува“* each consent. Today the mentor's click in the system is
the consent; nothing holds a signed paper. V43 freezes the decision once it has had effect
but leaves `document_ref` editable, so a scan can be attached later.

**What breaks if wrong:** if the signature must be on paper, a click is not a consent and V3
admits candidates without one. The fix is a CHECK (or V3's gate) requiring `document_ref`
when `granted`, plus an upload on the mentor's screen.

## 19. Does a supplement to the mentor list need the Стручен совет again?

**Status: open. Encoded reading (V47): no. The board confirms the list before publication.
A change while the конкурс is a DRAFT undoes that confirmation. The supplements Art. 46(2)
allows during the application period do not.**

Art. 8 has the Стручен совет *„ја потврдува листата на слободни ментори“*. Art. 46(2) lets the
совет supplement the list with new mentors and freed places within the application period,
and says nothing about confirming the supplement.

**What breaks if wrong:** if every version of the list needs the board, a mentor added after
publication supervises without a confirmation. The fix is to drop the `c.status = 'DRAFT'`
condition in `clear_mentor_list_confirmation()`. Then the screens must tell candidates that
a mentor is "pending confirmation", and decide whether such a mentor can already be
proposed.

## 20. Is a mentor with no recorded решение or звање accredited?

**Status: open. Encoded reading (V57): yes. Nine of the 46 in Табела 8.1 of the elaborate
have no decision number, and they are seeded as accredited mentors with
`accreditation_decision_no` NULL. A professor whose звање is not recorded (`academic_rank`
NULL) may also be put on a конкурс's list.**

Art. 45(2) requires accreditation *„од страна на Одборот за акредитација“*. Табела 8.1 lists
Арменски, Спасов, Ајановски, Триводалиев, Мирчева, Илиевска, П. Рибарски, Михајлоска and
Китановски as accredited mentors but gives no решение for them. Табела 7.1 gives no звање for
the teachers who are not in Табела 8.1.

**What breaks if wrong:** if a mentor without a recorded решение is not accredited, V57 lets
nine people supervise who may not. The fix is to make `academic_rank` and the decision
columns required in `enforce_mentor_eligibility()` once the служба has filled them in.

---

## 21. Who files the молба for changing subjects, and what of the fee?

**Status: open. Encoded reading (V63): the student or their mentor files it; the fee is an
optional free-text reference.**

Art. 37(3): *„Промена на избраните предмети е можна со поднесување молба за промена на
предметот, со плаќање надомест утврден со акт на Универзитетот.“* It does not say who files
the молба. Art. 37(1) has the student choose the subjects *„во договор со менторот“*, so
both may file it. The fee's amount is set by a University act outside this system, so V63
keeps only a reference (a receipt number), and does not require it.

**What breaks if wrong:** if only the student may file, drop `'MENTOR'` from
`subject_change_request_requester_ck` and the mentor's form. If the совет must see the fee
paid before deciding, make `fee_reference` required when the молба is approved.

---

## 22. A mentor's places: per person per конкурс, and what happens when they run out?

**Status: open. V64 and V65 implement one quota per mentor per конкурс (RC.20). A candidate
whose mentor is full goes to the rejected прелиминарна листа with `NO_MENTOR_CAPACITY`, and
the line moves to the next candidate (RC.14).**

Art. 20(3): *„Запишувањето … се врши според бројот на слободни места на акредитираните
ментори“.* An accredited mentor's occupied places count across every programme of the конкурс.
V65 requires the same quota for every accreditation of the mentor in that конкурс. If old
programme quotas disagree, the migration uses the lowest quota. A candidate who already holds
a place keeps it when moving to final acceptance or enrollment.

When a high-ranked candidate's mentor is full, the build used to roll back and the совет could
not form the lists. Art. 20(3) makes the mentor's free places a condition of enrolment, so the
candidate is not admitted on that mentor, and the place goes to the next on the ranking.

**What breaks if wrong:** programme quotas would require changing both the occupancy count
and the shared-quota constraint. If the совет should choose another mentor for the candidate,
the list-building workflow needs to present the conflict for a decision.

---

## 23. Which council reviews subjects chosen from another programme?

**Status: open. Encoded reading (V72): the совет на студиската програма (`SP_COUNCIL`). Its
review holds until the candidate gets an elective it did not cover, and it blocks nothing.**

The elaborate, p.18: *„Во случај на избор на предмети од друга студиска програма, Советот на
докторски студии го разгледува изборот на кандидатот и презема мерки за да обезбеди соодветно
непреклопување на наставните содржини на избраните предмети.“* This is the only place the
elaborate names a „Совет на докторски студии“, and the Правилник has no body of that name: it
has the совет на студиската програма (Art. 11) and the Стручен совет за докторски студии
(Art. 8). The first decides on subjects already (Art. 37(4)), and knows their contents, so V72
takes it to be that one.

Two more things the sentence leaves out:

1. **When.** It gives no рок and does not say the mentor must wait. Encoded: the mentor may
   sign, and the candidate enroll, before the review.
2. **What the measures may be.** Encoded: free text, shown to the mentor. The system does not
   change or block a subject because of them.

**What breaks if wrong:** if the Стручен совет is meant, the role changes in
`enforce_cross_programme_review()`, in `SecurityConfig` and on the menu link; the records keep
their shape. If signing must wait for the review, add a check of
`selection_needing_council_review` to the signing trigger and to `SelectionRules.canSign()`.

---

> **#24–#27 belong to the Art. 42 module** too, with the same sources as #9–#13.

## 24. Is the seminar's записник a second document, or the рецензија?

**Status: open. Nothing is built yet. Planned reading (A42.4a, A42.4d, A42.4e): one document,
the рецензија, signed by the three members and then validated by the координатор.**

- **Art. 42(2)** asks for the рецензија only: *„Комисијата изготвува рецензија за трудот и ја
  доставува до советот на студиската програма“*, and it is the рецензија that goes into the
  досие. The записник is asked for conferences (Art. 42(4)).
- **Docx §5.1:** *„На нашиот факултет трочлената комисија за рецензија на семинарскиот труд,
  ЗАДОЛЖИТЕЛНО подготвува и потпишува записник за семинарот, кој дополнително координаторот на
  студиската програма треба да го одобри и потпише.“*
- **Docx §2.2** describes the same thing under another name: *„извештај со рецензија на која ќе
  бидат потпишани сите членови“*, which the координатор *„треба да го потпише (валидира)“*.

The two docx passages have the same authors, the same signatures and the same validation, so they
most likely mean one paper. The docx's own list of documents (§5.5) has no seminar записник.

**What breaks if wrong:** the записник needs its own record, three signatures of its own and its
own printout, and the validation step (REVIEWED → PASSED) waits for both. That is an additive
migration, cheaper to know **before A42.4a** than after. Ask for an example of each form.

## 25. Where does the student present the seminar paper?

**Status: open. Encoded reading (V59–V61): nowhere separately. The seminar ends with the
рецензија, and its paper is presented at the next annual conference (СЕМ-1 at КОНФ-2, СЕМ-2 at
КОНФ-3).**

- **Art. 42(2)** gives a seminar no presentation. **Art. 42(4)** has the student present *„рецензираниот
  труд од семинарот во претходниот семестар“* at the conference.
- **Docx Y2-S3-08:** *„Презентирање на истражувачките резултати (**на годишна конференција**)“*.
- **Docx Y3-S5-07**, the same step for the second seminar, names no place, only *„Според Водичот“*.
- **The order is the problem.** Both tables put the presentation *before* the валоризација of the
  seminar (Y2-S3-09, Y3-S5-08), yet the conference is a semester later.

**Encoded:** the seminar's 3 ECTS do not wait for a presentation. КОНФ-2 and КОНФ-3 accept a
seminar paper that is REVIEWED or PASSED (V61).

**What breaks if wrong:**
- If the seminar has a session of its own, it needs a date, a venue and an agenda. V59 already
  lets a seminar go through SCHEDULED and PUBLISHED; the agenda order is kept for conferences only.
- If the 3 ECTS are earned only after the conference talk, REVIEWED → PASSED has to wait for it.

## 26. Can a student submit, or correct, after the deadline?

**Status: open. Encoded reading (V60): no. A submission, and a corrected one, is accepted only
while the event is OPEN and its deadline has not passed.**

Diagram A.1 receives documents until *„краен рок?“*, and that decision has no `[не]` branch; we
read it as "wait until the deadline passes". Art. 42 names no deadline for applying.

**The corrections are the harder half.** The organiser may return a submission after the
deadline, while the student may then no longer resubmit. A пријава submitted on the last day and
returned the day after is stuck: the student can only withdraw it. The deadline is entered when
the event is opened, and no screen moves it later.

Possible answers:
- **A.** The deadline is final for corrections as well. Then the organiser has to check everything
  before it, and the screen should not offer a return afterwards.
- **B.** A first пријава must be in time, and a returned one may be corrected after the deadline,
  until the list of students (O12) is sent.
- **C.** The organiser may move the deadline while the event is OPEN.

**What breaks if wrong:** B is one `UPDATE` of `windowed` on the `RETURNED → SUBMITTED` row, plus an
upper limit if there should be one. C is a field on the event's screen; the database already allows it.

## 27. Which organisational steps does the system run, and which does it only record?

**Status: open. The docx promises the answer (§2.3: *„Овој дел ќе пробаме да го поедноставиме
… имплементациските детали заедно ќе ги специфицираме!“*) and it has not been given. Encoded
reading: the table below.**

| Step (docx §2.3, diagram A.1) | Today |
|---|---|
| Annual academic calendar, by the Стручен совет | **Outside.** Nothing holds it; an event is not checked against it |
| Schedule of the conferences and seminars, by the Совет | **Recorded.** The координатор or the Совет creates the events one by one |
| Appointing the commissions | **Run by the system** once A42.3 is built; until then, outside |
| O12 sent to the школа | **Outside.** The system prints the list (`/activities/events/{id}/o12`); the faculty sends it. Our sources name the form but do not contain its template, so the columns (number, student, матичен број, mentor, title) and the signature of the раководител are ours, **to be checked against the real О12** |
| The школа returns a date and a претставник | **Recorded.** The координатор enters both when scheduling the event (V59) |
| Publication of date, venue and agenda | **Run by the system** as a step of the event; the public page is A42.1f, the 7-day notice (Art. 42(4)) A42.1c |

**What breaks if wrong:**
- If the calendar must be enforced, it needs a table of its own, and creating an event is checked
  against it.
- If the школа should answer in the system, the Стручен совет needs a screen on which to accept the
  list and enter the date and its претставник. Both steps are additive: the event keeps its statuses.
- If the date and the претставник should not be recorded at all, SCHEDULED stops requiring them.


## 28. How is a payment proven, and who records it?

**Status: open. Encoded reading (V81): the служба records a payment once it has confirmed it,
and nothing else counts as paid.**

Art. 88(1) says doctoral students pay школарина, and Art. 74(3) and 76(6) name reduced fees for
re-enrolment. Nothing says how a payment is proven or who keeps the record. The служба keeps the
матична книга (Art. 89), so V81 gives it the record: it enters the amount, the date and the
number of the уплатница or bank statement, and the database stamps who did. A recorded payment
is never edited; a mistake is corrected through `app.admin_override`. The fee schedule on the
конкурс (`call_study_program.tuition_amount`) is not a payment, and the system collects no money.

Possible answers:
- **A.** As encoded: the служба confirms and enters each payment.
- **B.** The faculty's finance office exports confirmed payments, and the system imports them,
  matched by матичен број.
- **C.** Instalments: a semester's fee is paid in parts, so "paid" means the sum reaches the
  amount owed, which then has to be recorded per student.

**What breaks if wrong:** B adds an import screen that writes the same table; who may record is
a row in `student_record_keeper`. C needs the amount owed per student and semester, and changes
when the homepage stops reminding (PSF-75): today one confirmed semester fee clears it.


## 29. Course grades: who records them, on what scale, and what a drop does to them

**Status: open. Encoded reading (V82, RC.17b): the proposal's assumptions for Q1 and Q2, and the
cheapest option for Q15 and Q18 (`notes/rc17-credits-design.md` §9).**

| Question | Encoded |
|---|---|
| Q1 Who records a grade? | The служба (`ADMIN_OFFICE`), from the signed записник or индекс, whose reference is required. A row in `student_record_keeper` |
| Q2 The scale? | 6–10 for a pass. A fail is `NOT_COMPLETED`, without a grade |
| Q15 A молба drops a subject that has attempts? | Refused: `course_attempt_enrolment_fk` restricts the delete, so the approved молба fails with its own message. The attempts are the student's record |
| Q18 Who creates the first attempt? | The служба, when it records the first result. Nothing is back-filled; a subject with no attempt shows "no result recorded" |

Two further readings, not in the proposal:
- **Art. 78(2):** a student on hold may sit exams, so an attempt is accepted for a student who is
  `ENROLLED_DOCTORAL` or `ON_HOLD`, never `INTERRUPTED` or `ENDED`.
- **Art. 74(2) "в наредниот семестар":** read as "a later semester", not exactly the next one.
  The re-enrolment runs in the student's current semester (A42.0d), which must be later than the
  failed attempt's.

**What breaks if wrong:** Q1 is a row. A 5-to-10 scale with a recorded 5 changes
`course_attempt_grade_ck` and `course_attempt_passed_ck`. Q15 option (b), mark a dropped subject
instead of deleting it, changes how V63/V67 carry out a drop. Q18 (a) needs a back-fill and a
trigger on enrolment.


## 30. What must a student be reminded of, and by when?

**Status: open. Encoded reading (PSF-75): remind only of what the records can prove is still
open, with no deadline, and no exam registration.**

The homepage reminds a studying student of a semester's tuition with no confirmed payment
(#28) and of a course not completed and not enrolled again (Art. 74(2), #29). Three things the
ticket asks for have no source:

- **Due dates.** Neither the Правилник nor the конкурс gives a date by which a semester's
  tuition is paid, or by which a course is enrolled again, so no reminder shows one and none
  says "overdue".
- **Exam registration.** The Правилник says only that the student „ги положи сите испити“
  (Art. 76(1)); exam periods and registration are the faculty's, outside the system. Nothing is
  shown.
- **Enrolling a semester.** Who records a new semester is A42.0d (V71). The tuition reminder
  follows the semester recorded there.

**What breaks if wrong:** a due date is a column on the конкурс or a calendar table, read by the
reminder query. Exam registration needs exam periods and a registration per attempt: a table
next to `course_attempt` (V82), and one more `UNION` branch in the reminders.

---

## 15. The doctoral student's status: what RC.15 had to assume

**Status: open. Encoded: V35, built on a reading of Art. 76–79 and 86 on 2026-12-07.**

What the articles settle, and is encoded as such: мирување stops the Art. 76 clock (77(4))
and прекин does not; a student may return from both (78(3), 79(3)); a status that has ended
does not come back — the person „може повторно да конкурира“ (76(4)), with earlier exams
recognisable by the совет (76(5)); the рок may be extended by at most 2 years, before it
runs out (76(3)).

What had to be assumed:

1. **Art. 79(1) — does „подолго од 3 семестри“ govern both halves?** The text is „доколку
   не запише семестар, а ги исполнил условите за тоа, или ако не извршил ниту една од
   обврските подолго од 3 (три) семестри“. Read one way, missing a single semester is
   already a прекин; read the other, both need three. `regulations-audit.md` takes the
   second. **Encoded: neither** — a person records the прекин, with a note. The screen points
   at a student with no new semester for more than three semesters (18 months), when both
   readings agree. It looks at semesters only: earned credits are not recorded (RC.17).
2. **Voluntary withdrawal.** Art. 76–79 name two endings (76(2), 78(4)); Art. 86(1) sends
   the rest to the Закон за високото образование. A student who simply asks to leave is not
   named. **Encoded:** recorded as `BY_LAW`, which requires a note saying what happened.
3. **When the 6 years start.** Art. 76(1) says „од денот на почетокот на семестарот во кој
   се запишал“. The semester start date is not recorded (#13, A42.0d). **Encoded:** the конкурс's
   `teaching_starts_on`.
4. **Who records a change.** Art. 77(3) and 76(3) give the decisions to the совет на
   студиската програма; nothing says who enters them. **Encoded:** `/students/**` is open to
   `SP_COUNCIL`, `COORDINATOR` and `SYSTEM_ADMIN`, and the decision's number is required for
   a мирување and an extension.
5. **Nothing is automatic.** 76(2) and 79(1) describe conditions that arise by themselves.
   **Encoded:** the screen points at the student; a person ends the status. An ending cannot
   be undone and 3 is an assumption, so a wrong date must not end anybody's studies.
6. **The mentor's place (77(5), 79(2), 86(2)).** **Encoded (V75):** an ended status takes no
   place (86(2)). Places are counted per конкурс (V64), so it is freed in the конкурс the
   student enrolled through; a later one states its own number. The programme's places
   (Art. 20(5)) are not freed, because 86(2) names only the mentor's. A new student in the
   place of one on hold or interrupted (77(5), 79(2)) is RC.16.
7. **A returning student's матичен број.** 76(4)–(6) describe re-applying and recognising
   credits, not the number. **Encoded:** a new application gets a new досие, as any other.
8. **A successful defence** is not an ending here; the defence is not built.
9. **When the 15 days of 78(3) start.** The article says „по истекување на настапување на
   причините за мирување“. **Encoded (V75):** from the date the мирување was granted until,
   which is optional. Without one, the screen says nothing.

**What breaks if we guess wrong.** 1 and 5 only decide who presses the button. 3 moves
every student's рок by the gap between the start of teaching and the start of their
semester. 2 is the one a student would feel: if the Закон treats withdrawal differently
from a loss of status, `BY_LAW` is too coarse.

---

## Findings that are settled

Not questions — verified readings. The first has since been **folded into the project conventions**
(*"`просек` is not one number"*) and into the schema; the other two are recorded
here only.

### Art. 21 does not define a single просек — ✅ now in the conventions and in the schema

The glossary maps просек → `gpa`, singular. Art. 21 requires *"просечен успех … (прв и
втор циклус студии **посебно**, односно на интегрираните студии), од најмалку 8"* —
each cycle separately. Meanwhile ECTS is *"најмалку 300 ЕКТС-кредити од првиот и вториот
циклус студии **збирно**"* — summed.

So the two thresholds aggregate differently over the same rows: **ECTS sums, GPA takes
the worst cycle.** This is why `prior_education` is a child table.

Demonstrated against PostgreSQL 17 (see `src/test/resources/db/V1_constraint_tests.sql`):
a candidate with cycle I = 7.90 and cycle II = 9.10 has a combined average of **8.50**,
which passes a naive `gpa >= 8.00` check, while Art. 21's посебно reading takes **7.90**
and rejects them. A single `gpa` column admits candidates the Правилник excludes.

### Art. 22 is the regulation's own U5

The project conventions describe U5 as "additional per-program conditions, configurable". Art. 22 is
exactly that, already in the Правилник, per faculty: Pharmacy, Medicine, Veterinary,
Dentistry, Architecture (специјалист, признавање најмногу 60 кредити), and Dramatic Arts
— the last requiring two films screened at festivals or two staged productions.

These are not academic thresholds at all, which means U5 cannot be modelled as "a few
more numeric limits". Out of scope for FINKI, but it establishes that per-programme
conditions are open-ended by law, not by preference.

### ELIGIBLE_WITH_EXCEPTION is an outcome, not a status

The status machine has `ELIGIBLE | INELIGIBLE`, but the eligibility rules have
three outcomes including `ELIGIBLE_WITH_EXCEPTION`. These are different axes: the
exception (Art. 21's 7.50 path) qualifies *how* a candidate is eligible, and the
`application.status` column deliberately does not carry it. It belongs on the
eligibility-evaluation table, with the U2 rule recording which threshold was applied.
