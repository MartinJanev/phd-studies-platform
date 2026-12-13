# Conventions — the rules every change follows

The domain vocabulary, the invariants that come from the regulations, and the handful of
project decisions that are easy to get wrong. **Read this before your first change.** Where to
put a file and how to name it is in [`onboarding.md`](onboarding.md); the commands are in
[`../STEP-BY-STEP.md`](../STEP-BY-STEP.md); what is built and what is left is in
[`../TASKS.md`](../TASKS.md).

---

## 1. The four rules broken most often

1. **Never change an application's status with `save()`.** Always go through
   `ApplicationTransitionService` — it supplies the actor the audit trail requires, and the
   database rejects anything else anyway.
2. **Never hardcode an actor role. Take it from `CurrentUser`.** The only exceptions are a
   candidate acting on their own application (`CANDIDATE`) and the administrative override
   (`SYSTEM_ADMIN`). See [§6](#6-deliberate-ambiguities--do-not-resolve-these-in-code) for why.
3. **Never hardcode a user-facing string.** Add the key to **all three** of
   `messages.properties`, `messages_en.properties`, `messages_mk.properties`.
4. **Never hardcode a legal number.** GPA 8.00 / 7.50, ECTS 300 / 360 and every deadline are
   configured per `Call` / per `StudyProgram`.

```java
// ✅ adapts for free when the professor settles who performs this step
transitions.transition(id, ApplicationStatus.ELIGIBLE,
                       currentUser.role().orElseThrow(), currentUser.requireUsername());

// ❌ freezes a guess into code, in a place nobody will remember to grep
transitions.transition(id, ApplicationStatus.ELIGIBLE, ActorRole.SP_COUNCIL, user);
```

---

## 2. Glossary (MK → code term)

Domain terms come from the Macedonian source documents. Use these — **do not invent new
translations, and do not transliterate.** A term that is missing here is a question, not a
licence to coin one (see open question #4, раководител).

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
| просек | `gpa` — **per prior study, never one combined average** (see [§3](#3-просек-is-not-one-number-art-21)) |
| претходно завршено образование | `PriorEducation` |
| рок | `deadline` |
| докторски семинар / годишна конференција (Art. 42) | `ActivityKind.SEMINAR` / `ActivityKind.CONFERENCE` |
| активност по Art. 42 (СЕМ-1, КОНФ-2, …) | `ActivityDefinition` |
| одржување / термин на семинар или конференција | `ActivityEvent` |
| пријава O9-ПДС / O11-ГК | `ActivitySubmission` — **not** `Application`, which is the кандидатура |
| тричлена комисија (за семинар / за конференција) и нејзин член | `Commission`, `CommissionMember` |
| рецензија — what the **seminar** commission writes about the paper (Art. 42(2)) | `review` |
| записник — what the **conference** commission writes about the public presentation (Art. 42(4)) | `minutes` |

**The forms of Art. 42.** The Правилник does not name these codes; they and the titles are from
[`seminars-conferences.md`](../sources/seminars-conferences.md) (§4.4, §5.5, diagram A.1).

| Form | Macedonian title | Code term |
|---|---|---|
| О9-ПДС | Пријава за докторски семинар | `O9_PDS` — the student's form, uploaded with the `ActivitySubmission` (V62) |
| О10-СТ | Упатство за изгледот и содржината (на семинарскиот труд) | `O10_ST` — a guideline to follow; nobody submits it, so it is not an `activity_document_type` |
| О11-ГК | Пријава за годишна конференција | `O11_GK` — the student's form, uploaded with the `ActivitySubmission` (V62) |
| О12 | Список на студенти пријавени за годишна конференција | `O12` — made by the раководител from the submissions, not uploaded: printed from `/activities/events/{id}/o12` |

The code term is all Latin letters, with `_` for the hyphen. The sources mix a Latin O, a Cyrillic
О and even a zero („09-ПДС“) for the same form, so **search for the rest of the code**
(`9-ПДС`), and write a Cyrillic О in Macedonian text on the screen, as the bundles do.

---

## 3. `просек` is not one number (Art. 21)

Art. 21 aggregates its two thresholds **differently over the same prior studies**:

- **ECTS — збирно.** *"најмалку 300 ЕКТС-кредити од првиот и вториот циклус студии
  **збирно**"* → summed across cycles.
- **Просек — посебно.** *"просечен успех … (прв и втор циклус студии **посебно**, односно на
  интегрираните студии), од најмалку 8"* → **every cycle** must clear the bar on its own.

So `gpa` lives on `PriorEducation`, one row per completed prior study, and U2 is
`MIN(gpa) >= gpa_min`, not `AVG(...)`. A single `gpa` on `Application` **admits candidates the
regulation excludes**: cycle I 7.90 + cycle II 9.10 averages 8.50 and passes a naive check,
while Art. 21 takes 7.90 and rejects. `AcademicReviewServiceTest` holds exactly this case.

---

## 4. Invariants that must never be violated

These come from the regulations, not from preference. Enforce them in the domain layer **and**,
wherever a constraint can express them, in the database.

1. **Anonymization.** Published preliminary and final lists show `applicationCode`, never the
   candidate's name. The code↔identity mapping is visible only to the candidate and the study
   programme council.
2. **Mentor capacity.** No candidate is accepted beyond the free-slot capacity of accredited
   mentors; admissions reconcile with mentor slots and the call's `availableSlots`.
3. **Final list immutability.** Once published, the final list changes only through an
   explicit, audited administrative procedure.
4. **Deadlines are hard.** Submission, appeal and enrollment are rejected outside their
   configured windows. Deadlines live on the `Call`, never in code.
5. **Every rejection is structured.** `INELIGIBLE` carries a machine-readable reason code
   (insufficient ECTS, insufficient GPA, no valid English proof, prior studies not appropriate,
   incomplete documents, no mentor capacity, additional conditions unmet) — not free text alone.
6. **Full audit trail.** Every status change records actor, timestamp and reason. Decisions on
   appeals and eligibility are legal acts.
7. **Configuration over code.** Conditions, criteria, required documents, slot counts and
   deadlines are configured per `Call` / `StudyProgram`.

   **The one deliberate exception: Art. 20(4)'s five months** (`call_published_5_months_ck`,
   V1, `INTERVAL '5 months'` in the CHECK). It stays in the schema, for three reasons:
   - **It is not a condition the конкурс publishes; it is a rule the конкурс must obey.**
     ECTS, GPA, the English level and the U5 conditions are configured per
     `call_study_program` because Art. 20(5) puts the *услови за запишување* in each конкурс
     and the Правилник lets them differ by programme (the 7.50 exception, 360 ECTS for
     integrated studies, Art. 22's additional conditions). Art. 20(4) binds the faculty's
     publication of every конкурс alike and has no per-конкурс or per-programme value.
   - **Configuring it could only weaken it.** A per-конкурс value would still need a floor of
     five months to stay lawful, so it could never be anything but five months or more — and
     "more" is already allowed, since publishing earlier satisfies the CHECK. The setting
     would only add a way to undercut the law.
   - **It changes only when the Правилник does,** and an amended Правилник is a migration,
     like every other rule encoded from it (the lifecycle, the transition matrix).

   This applies to universal Правилник rules only. A number the Правилник lets a programme
   or a конкурс set belongs in configuration. If a later Правилник lets the notice period
   vary, move it then, onto `call`, with five months as the default.

### Eligibility conditions

| | Condition | Computed? |
|---|---|---|
| **U1** | Appropriate prior education: 300 ECTS across cycles I+II; old-system postgraduate with 60 credits recognised; regulated professions ≥ 300; integrated studies 360 | Yes |
| **U2** | GPA ≥ 8.00 per cycle; exceptionally ≥ 7.50 where the programme defines the exception | Yes |
| **U3** | English at B2 or equivalent — Faculty of Philology certificate, international certificate, or a prior degree taught in English | Yes |
| **U4** | Appropriateness of prior studies — a **human decision** by the council | No |
| **U5** | Additional per-programme conditions (Art. 22) | Configurable |

Each evaluates to `ELIGIBLE`, `ELIGIBLE_WITH_EXCEPTION` or `INELIGIBLE`. The rules live in
`eligibility/` as pure Java — no Spring, no database — so they test in milliseconds.

### Status machines

```
Application: DRAFT → SUBMITTED → UNDER_ADMINISTRATIVE_REVIEW → UNDER_ACADEMIC_REVIEW →
             ELIGIBLE | INELIGIBLE → RANKED → PRELIMINARY_ACCEPTED | PRELIMINARY_REJECTED →
             APPEAL_SUBMITTED → FINAL_ACCEPTED | FINAL_REJECTED → ENROLLED
             (WITHDRAWN from most states)

Call:        DRAFT → PUBLISHED → ACTIVE → CLOSED → ARCHIVED
```

The legal edges are **rows** in `allowed_transition`, keyed on actor role, and a database trigger
refuses anything else. Which edges exist and why: [`transition-map.md`](transition-map.md).

---

## 5. Actors

| `ActorRole` | Macedonian | Notes |
|---|---|---|
| `CANDIDATE` | Кандидат | Acts only on their own application |
| `ADMIN_OFFICE` | Административна служба | Document completeness |
| `COORDINATOR` | Координатор | Конкурс setup; may *prepare* an academic assessment, never conclude it (V39). Bound to the programmes assigned to the account (V36): ask `ProgrammeAccess`, never assume "any coordinator" |
| `MENTOR` | Ментор | Art. 31 consent; performs no status transition of its own |
| `SP_COUNCIL` | Совет на студиската програма | The legal acts (Art. 23(1)) |
| `DOCTORAL_BOARD` | Стручен совет за докторски студии | Authors every `FINAL_*` |
| `DEAN` | Декан/директор | Signs the договор (Art. 32(2)); performs no status transition (V42) |
| `SYSTEM_ADMIN` | Систем администратор | Unrestricted (V10); still fully audited |

Authorization is enforced **per transition, in the database**. `SecurityConfig`'s URL rules are
only a coarse outer gate — they cannot express "this role may make this transition from this
state".

**A role can also be bound to a study programme** (V36). Which roles are is a column,
`actor_role.programme_scoped`; who holds which programme is `app_user_study_program`. A service
that reads or writes something belonging to a programme takes `(role, username)` — on its
reading methods too — and asks `ProgrammeAccess`: `scopeOf(...)` to filter a list,
`require(...)` to refuse a single record. Do not test for a particular role.

---

## 6. Deliberate ambiguities — do not resolve these in code

**Read this before you "clean up" anything that looks redundant.** The source documents
contradict each other in places. Where they do, both readings are encoded and the question is
left open. That duplication is a decision; removing it is a regression.

- **Who creates a конкурс — координатор or совет?** The spec's use-case list says
  координатор, its workflow Фаза 1 says совет, and `/calls/**` admits both. It will be settled
  from real use. *Settled since:* who performs the academic review. The spec contradicted
  itself and V12 granted both, but the Правилник makes it the совет's act (Art. 11, 23(1),
  27(2), 28(2)–(3)), so V39 removed the координатор's rows — one migration and one
  `SecurityConfig` line, as predicted, because nobody had hardcoded a role (RC.1).
- **The unanswered regulatory questions** — one конкурс per year, which list is appealable,
  what "верзионирање" means, раководител vs координатор, the досие after a reversed enrollment,
  and more — are each in [`open-regulatory-questions.md`](open-regulatory-questions.md) with the
  reading currently encoded and what breaks if it is wrong.
- **The status machine runs on reversible defaults** (D1–D6 in
  [`transition-map.md`](transition-map.md)). Because edges are rows, a correction is an
  `INSERT`/`DELETE` in a later migration, never a logic rewrite. Keep it that way.

**Hit a new ambiguity?** Do not invent a rule — these are legal acts. Add it to
`open-regulatory-questions.md`, encode the cheapest reversible reading if something must exist
to proceed, mark it as an assumption, and say so in the PR.

---

## 7. The source documents

`docs/sources/regulations.pdf` (the Правилник) and `docs/sources/professor-spec.pdf` are the
source of truth; when code and they disagree, the documents win. Never modify them.
`kni_doktorski_elaborat.pdf` is the source of the course catalogue (V22/V23), and
`seminars-conferences.md` is the text form of the Art. 42 material.

- **Building a feature:** the spec is the requirement list.
- **Enforcing a rule:** the Правилник is the authority, and a citation must point at an article
  that actually says it. If a rule exists only in the spec, cite the spec.
- **Read the article, not our notes about it.** Art. 20(5) says *"износот на школарината **и
  другите давачки**"* — plural — and was once ticked as done against a single column.

They are scanned two-column PDFs; read them as text:

```sh
pdftotext -layout docs/sources/regulations.pdf /tmp/reg.txt      # brew install poppler
grep -n "Член 2[0-9]" /tmp/reg.txt
```

---

## 8. Database and migrations

**We own our database.** It is standalone; nothing here touches FINKI's shared
`finki-services-db`, and `reference/` is a guide to entity shape and naming only — not to its
schema, its migration numbering or its shared-database setup.

- The schema is the primary deliverable: real foreign keys, CHECK and UNIQUE constraints, and
  triggers for the invariants. A rule that *can* be a constraint *should* also be one.
- The audit trail is columns with constraints — actor, timestamp, structured reason — never a
  JSON snapshot.
- Migrations are `V<n>__snake_case.sql`, plain sequential integers. The next number is one past
  the highest in `src/main/resources/db/migration/`; **claim it in the group chat first.** There
  is no V13, deliberately.
- Every migration cites in its header the article it enforces (or the elaborate's table, for
  the course catalogue).
- **Never edit an applied migration.** Flyway checksums them and refuses to start.

## 9. Tests

JUnit 5 + Spring Boot Test, and Testcontainers for anything that needs PostgreSQL — never H2,
because what we assert is PostgreSQL's constraint behaviour. Mandatory, not aspirational:

1. **Every eligibility rule**, U1–U5, across all three outcomes.
2. **Every state transition, including every rejection path** — wrong role, outside the window,
   illegal from → to. Rejections are what get audited.
3. **Every database constraint** gets a test proving the database rejects the violation.

CI runs the full suite on every pull request.
