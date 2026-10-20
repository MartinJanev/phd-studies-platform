# Open regulatory questions

Ambiguities found while reading `docs/sources/regulations.pdf` (Правилник, Универзитетски
гласник бр. 530, 31.12.2020) against `docs/sources/professor-spec.pdf`. CLAUDE.md says to ask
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

**Status: open. Encoded reading: no, never — and that reading has now cost us once.**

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
