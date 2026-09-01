# Open regulatory questions

Ambiguities found while reading `docs/regulations.pdf` (Правилник, Универзитетски
гласник бр. 530, 31.12.2020) against `docs/professor-spec.pdf`. CLAUDE.md says to ask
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

**Why unclear:** the spec says *"Системот треба да поддржи верзионирање на конкурсот со
следните статуси: draft, published, active, closed, archived"*, which reads as though
the statuses *are* the versioning. But CLAUDE.md lists the lifecycle and versioning as
separate properties.

**The real question:** must a superseded **published** конкурс be retained as a distinct,
retrievable document? A конкурс is a legal act that candidates rely on; if it is amended
after publication, the version a candidate applied under is arguably the one that binds
them. If so, `version` is not a lock counter but a full temporal table, and the current
column is the wrong mechanism entirely.

---

## 4. раководител vs координатор — one role or two?

**Encoded:** nothing. `study_program` has no head/coordinator FK yet (deferred with the
mentor tables).

**The conflict:**

- Art. 32(2): the договор за студирање is signed by *"раководителот на студиската
  програма"*.
- The professor's spec lists the actor as *"Координатор на студиска програма"*.
- CLAUDE.md's glossary maps координатор → `Coordinator` and has **no entry** for
  раководител.
- FINKI's site names a **Раководител** per programme (Информатика — проф. д-р Билјана
  Тојтовска Рибарски; Компјутерски науки и инженерство — проф. д-р Слободан Калајџиски).

CLAUDE.md forbids inventing translations, and раководител is not in the glossary. If the
two words denote the same person, the glossary needs the synonym recorded. If they are
distinct roles (a coordinator who runs admissions vs. a head who signs contracts), then
`StudyProgram` needs two references and the authorization model needs both.

---

## 5. What happens to the студентско досие when an enrollment is reversed?

**Status: open. Encoded reading: nothing — and that is currently a data-integrity hole,
not a decision.**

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
That is a containment, not an answer. Filed as **TX.8** in `TASKS.md`.

---

## Findings that are settled

Not questions — verified readings. The first has since been **folded into CLAUDE.md** (see
its *"`просек` is not one number"* section) and into the schema; the other two are recorded
here only.

### Art. 21 does not define a single просек — ✅ now in CLAUDE.md and in the schema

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

CLAUDE.md describes U5 as "additional per-program conditions, configurable". Art. 22 is
exactly that, already in the Правилник, per faculty: Pharmacy, Medicine, Veterinary,
Dentistry, Architecture (специјалист, признавање најмногу 60 кредити), and Dramatic Arts
— the last requiring two films screened at festivals or two staged productions.

These are not academic thresholds at all, which means U5 cannot be modelled as "a few
more numeric limits". Out of scope for FINKI, but it establishes that per-programme
conditions are open-ended by law, not by preference.

### ELIGIBLE_WITH_EXCEPTION is an outcome, not a status

CLAUDE.md's status machine has `ELIGIBLE | INELIGIBLE`, but the eligibility rules have
three outcomes including `ELIGIBLE_WITH_EXCEPTION`. These are different axes: the
exception (Art. 21's 7.50 path) qualifies *how* a candidate is eligible, and the
`application.status` column deliberately does not carry it. It belongs on the
eligibility-evaluation table, with the U2 rule recording which threshold was applied.
