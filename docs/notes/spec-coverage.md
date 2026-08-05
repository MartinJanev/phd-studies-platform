# Specification coverage — what is built, what is not

Checked line by line against `../professor-spec.pdf`. Updated 2026-08-05.
Use this to pick work; use [`work-split.md`](work-split.md) for who does it.

Legend: ✅ done · 🟡 partial · ❌ not started

---

## Актери

| Actor | Role code | State |
|---|---|---|
| Кандидат | `CANDIDATE` | ✅ registers, applies, uploads, tracks |
| Координатор на студиска програма | `COORDINATOR` | 🟡 can create конкурси; academic-review screens missing |
| Ментор | `MENTOR` | ✅ sees candidates, grants Art. 31 consent |
| Стручен совет за докторски студии | `DOCTORAL_BOARD` | 🟡 transitions exist, no screens |
| Систем администратор | `SYSTEM_ADMIN` | ✅ role switching, edit/delete/force status |
| Административна служба | `ADMIN_OFFICE` | 🟡 transitions exist, no screens |
| Совет на студиска програма | `SP_COUNCIL` | 🟡 transitions exist, no screens |

---

## Управување со конкурс

Art. 20(5) requires the конкурс to state:

| Field | State |
|---|---|
| академска година | ✅ |
| назив на конкурс | ✅ |
| назив на студиска програма | ✅ (per programme, via `call_study_program`) |
| **организатор/единица** | ❌ **not modelled** — FINKI-only for now, needs a column |
| број на слободни места | ✅ per programme |
| листа на ментори | 🟡 table + capacity enforced; **no screen to accredit a mentor** |
| **времетраење на студиите** | 🟡 on `study_program`, not restated per конкурс |
| **услови за запишување** | 🟡 the U1–U3 thresholds are configured; no free-text conditions field |
| **критериуми за селекција** | ❌ **not modelled** |
| висина на школарина | ✅ |
| услов/доказ за англиски | ✅ (`english_level_min`) |
| рокови (сите пет) | ✅ ordered and enforced |
| **други елементи** | ❌ **not modelled** |

**Versioning / statuses** — `draft, published, active, closed, archived`:
- ✅ all five are valid values and constrained
- 🟡 only `DRAFT → PUBLISHED` has a screen; `→ ACTIVE → CLOSED → ARCHIVED` cannot be
  driven from the UI
- ❓ whether a superseded *published* конкурс must be retained as a distinct version is
  still open — see `open-regulatory-questions.md` #3

---

## Управување со слободни места и ментори

| Requirement | State |
|---|---|
| број на слободни места | ✅ set when adding a programme to a конкурс |
| **број на места по ментор** | 🟡 stored (`call_study_program_mentor.slots`), **no screen** |
| **лимити по организациона единица/област** | ❌ **not modelled** |
| конкурс linked to accredited mentors with free places | 🟡 modelled; **no screen**, and *"утврдена пред објавување"* is not enforced |
| prevent admission over mentor capacity | ✅ **enforced by the database** (V3 trigger), tested |

**Who may do this** is open: the use-case list gives конкурс setup to the координатор,
workflow Фаза 1 to the совет. Both are currently permitted — see V12.

---

## Поднесување кандидатура

| Requirement | State |
|---|---|
| избор на студиска програма | ✅ |
| избор/предлог на ментор | ✅ only accredited mentors offered |
| внес на лични и контакт податоци | ✅ at registration |
| внес на податоци за претходно образование | ✅ |
| внес на просек | ✅ per cycle (Art. 21 *посебно*) |
| внес на истражувачки интерес | ✅ |
| прикачување документација | ✅ |

**Configurable required-document list per конкурс:**
- ✅ modelled (`call_study_program_required_document`) and drives the checklist
- ❌ **no coordinator screen to configure it** — currently only seeded
- Decision: the coordinator picks from the eight fixed types; creating *new* types is not
  allowed, `OTHER` is the escape hatch for *"други документи утврдени во конкурсот"*

**Automatic checks:**

| Check | State |
|---|---|
| сите задолжителни полиња пополнети | 🟡 HTML-level only |
| сите задолжителни документи приложени | ✅ DB-enforced; the message names the documents |
| документите во дозволен формат | 🟡 DB-enforced (FK), but the **error is raw** |
| почитувани роковите | ✅ DB trigger |

**Statuses** — all fourteen exist and are enforced by the guard. ✅

---

## Валидација на кандидатура

| Requirement | State |
|---|---|
| Администратор/служба: комплетност на документи | 🟡 rule enforced; **no review screen** |
| Координатор: соодветност, просек, критериуми, ментор | 🟡 `EligibilityService` computes; **no screen** |
| исход ELIGIBLE / ELIGIBLE_WITH_EXCEPTION / INELIGIBLE | ✅ computed and recorded |
| структурирана причина за одбивање | ✅ all seven reason codes, FK-enforced |

---

## Формирање листи · Приговори · Конечна листа · Запишување

| Area | State |
|---|---|
| Preliminary lists, anonymised by шифра | 🟡 schema + immutability done; **no screens** |
| Appeals (submit, decide, finality) | 🟡 schema + transitions done; **no screens** |
| Final list by the Стручен совет | 🟡 schema done; **no screens** |
| Enrollment, contract, three signatures, dossier | 🟡 schema done; **no screens** |
| Following one's own application status | ✅ shown on list and detail; a history timeline would be better |

---

## Shortest path to a complete demo

1. **Coordinator screens** — configure required documents; accredit mentors with slots;
   drive конкурс statuses. Small, and unblocks realistic setup. ← *next*
2. **Admin-office review screen** (Slice 2).
3. **Council screens** (Slice 3) — eligibility, ranking, preliminary lists.
4. **Appeals + final list** (Slice 4).
5. **Enrollment + contract** (Slice 5).
6. Polish: friendly "disallowed format" message; the missing Art. 20(5) fields
   (организатор, критериуми, други елементи) as one migration.
