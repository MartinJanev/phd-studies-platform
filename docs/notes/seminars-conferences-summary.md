# Seminars and annual conferences: what has to be built

**Sources read** (all in `docs/sources/seminars-and-annual-conferences/`):

| File | What it is |
|---|---|
| `Анализа и workflow за докторските семинари и годишните конференции на трет циклус студии.docx` | The analysis: activities, actors, preconditions, step tables, decision points, documents |
| `prijava za konferencija - opsto.drawio` | Activity diagram for **applying** to an annual conference |
| `odrzuvanje na konferencija - opsto.drawio` | Activity diagram for **holding** an annual conference |
| `prijava za seminar - opsto.drawio` | Activity diagram for **applying to and reviewing** a doctoral seminar |

The legal basis is **Art. 42** of Правилник бр. 530/2020 (supported by Art. 8, 11, 14, 43 and 50) plus the Водич за студентите (part II pp. 5–8 and part IV p. 10). A verbatim text conversion of every source is in `docs/sources/seminars-conferences.md`. **If this summary and the originals disagree, the originals win.**

> **The author asks us to keep two kinds of rule apart.** One is an **explicitly prescribed condition** (Правилник / Водич). The other is a **proposed system check** (an operational step the analysis suggests). Gaps in the sources must **not** become new mandatory rules without a decision by the competent body. This summary marks each rule as *prescribed*, *faculty practice* or *proposed*.

> §2.3 of the docx says: *"Овој дел ќе пробаме да го поедноставиме … имплементациските детали заедно ќе ги специфицираме."* The organisational procedure is meant to be **simplified**, and its details will be agreed together with the professor.

---

## 1. Scope: five mandatory activities, 18 ECTS

| Year | Sem. | Activity | ECTS | Form | Commission output |
|---|---|---|---|---|---|
| 1 | I | Preparatory activities | — | — | — (not a formal procedure) |
| 1 | II | **1st annual conference** (КОНФ-1) | 4 | O11-ГК | записник |
| 2 | III | **1st doctoral seminar** (СЕМ-1) | 3 | O9-ПДС | рецензија (+ записник, faculty practice) |
| 2 | IV | **2nd annual conference** (КОНФ-2) | 4 | O11-ГК | записник |
| 3 | V | **2nd doctoral seminar** (СЕМ-2) | 3 | O9-ПДС | рецензија (+ записник, faculty practice) |
| 3 | VI | **3rd annual conference** (КОНФ-3) | 4 | O11-ГК | записник |

All five fall under the category *„Предавања и друг вид комуникациски активности“*.

**The key distinction:** a **seminar produces a reviewed paper**, while a **conference produces a записник** of a public presentation.

---

## 2. Actors

| Actor (source term) | Responsibility | Existing `ActorRole` |
|---|---|---|
| Студент | Prepares the paper and presentation, submits the пријава, presents | `CANDIDATE` (enrolled → `doctoral_student`) |
| Ментор | Guidance, sits on both commissions; in diagram A.3 *forms* the seminar commission | `MENTOR` |
| Совет на студиската програма | Organises seminars/conferences, sets the schedule, appoints the seminar commission | `SP_COUNCIL` |
| Раководител на студиската програма | Coordination, the индекс signature; runs the conference application and the event in diagrams A.1/A.2 | `COORDINATOR` (open question #4: is раководител the same as координатор?) |
| Координатор на студиската програма | Validates (signs) the seminar commission's report, as faculty practice | `COORDINATOR` |
| Комисија за семинар (3 members) | Reviews the seminar paper and valorises the credits | new: commission membership |
| Комисија за конференција (3 members) | Records the public presentation in a записник and valorises the credits | new: commission membership |
| Универзитетски стручен совет / „школа за докторски студии на УКИМ“ | Academic calendar; appoints one member to each conference commission; receives O12, returns a date and representative | `DOCTORAL_BOARD` (open question #12) |
| Студентска / административна служба | Keeps the досие and the records | `ADMIN_OFFICE` |

### Two commission types (composition rules)

- **Seminar commission:** 3 members, appointed by the Совет на студиската програма, **as a rule** the mentor plus 2 members from the narrower scientific field. All 3 sign the review report, and the coordinator then validates (signs) it.
  - Conflict: diagram A.3 says the **mentor forms** it and *„советот на докторските студии“* approves it (open question #9; both readings are to be encoded).
- **Conference commission:** 3 members, a **strict** composition: one member of the Универзитетски стручен совет from the relevant area, plus the раководител or кораководител of the programme, plus the presenting student's **mentor**.

---

## 3. Shared organisational procedure (all activities)

1. The Универзитетски стручен совет issues the **annual academic calendar**.
2. The Совет на студиската програма sets the **schedule** of conferences and organises the seminars, according to the calendar.
3. **Commissions** are appointed. The Совет appoints the seminar commission. The conference commission follows the prescribed composition, including the Стручен совет member.
4. The conference's **date, venue and agenda (participants + paper titles)** are published on the unit's website.
5. That publication must happen **at least 7 days before** the conference. This is *prescribed* for conferences only; there is no equivalent deadline for seminars.

---

## 4. Per-activity requirements

### 4.1 Year 1, semester I: preparation (not built as a workflow)
Y1-S1-01…05: enrolment, course choice with the mentor, getting to know the field, literature review, choosing an area. Steps 03–05 are *recommended*, **not** credit conditions. Nothing to enforce.

### 4.2 Year 1, semester II: 1st annual conference (4 ECTS)
**Goal:** a public, short review of current literature in a specific research area.

| # | Condition | Status |
|---|---|---|
| C1 | Short written paper | mandatory |
| C2 | It reviews current literature from a concrete area | mandatory |
| C3 | A presentation of the paper | mandatory |
| C4 | Пријава O11-ГК submitted | mandatory |
| C5 | Public presentation held | mandatory to recognise credits |
| C6 | Записник by the 3-member commission | mandatory to record credits |
| C7 | Индекс signature by the раководител **(???) "we have never done this"** | uncertain (open question #10) |

- **No minimum page count, no review.** The paper is closer to an abstract behind a **~10-minute** presentation.
- Y1-S2-05, the "organisational check of the application", is *proposed*: no formal pre-approval commission exists.
- Per Art. 50, the year-1 60 ECTS (42 courses + 14 research + 4 КОНФ-1) is the **prerequisite for submitting a doctoral topic**. It allows the submission but does not approve it.

### 4.3 Year 2, semester III: 1st doctoral seminar (3 ECTS)
**Goal:** a seminar paper showing research elements tied to preparing the **doctoral project proposal**. This is the first activity with formal review.

| # | Condition | Status |
|---|---|---|
| S1 | Пријава O9-ПДС submitted | mandatory |
| S2 | Written paper **more than 5 pages** | mandatory |
| S3 | Content relates to the doctoral project proposal | mandatory |
| S4 | Follows guideline O10-СТ | per Водич |
| S5 | 3-member commission in place | mandatory |
| S6 | Review written | mandatory |
| S7 | Review delivered to the Совет | mandatory |
| S8 | Пријава, paper and review in the досие | mandatory |
| S9 | Индекс signature | for recording (open question #10) |

- **Faculty practice (not Art. 42):** the commission *must* also prepare and sign a **записник** for the seminar, which the coordinator approves and signs.
- The Водич also mentions presenting the results. Y2-S3-08 places that presentation **at the annual conference**.
- **Decision points:** D3 (formal requirements: pages, content, form → if not met, supplement first); D4 (review exists?); D5 (valorised?). The sources define **no grading scale and no negative or resubmission procedure**. Instead, the system must let **each commission member leave comments**, and the student acts on them and uploads a corrected version.

### 4.4 Year 2, semester IV: 2nd annual conference (4 ECTS)
**Goal:** a public presentation of the **reviewed paper from СЕМ-1**.

C8–C15: the СЕМ-1 paper exists **and is reviewed**, a presentation based on it, O11-ГК submitted, publication ≥ 7 days before (organisational duty), public presentation held, записник, индекс signature.

- **No new paper.** The input is the already reviewed СЕМ-1 paper.
- **D6:** is there a reviewed СЕМ-1 paper? If not, the student cannot proceed: the review must be completed first.
- Y2-S4-05 ("check the link to СЕМ-1") is a *proposed* organiser check.
- The proposal project (27 ECTS), thesis work (20) and mobility (6) are **not** prerequisites for this conference.

### 4.5 Year 3, semester V: 2nd doctoral seminar (3 ECTS)
**Goal:** a paper on **research results** tied to the doctoral thesis.

S10–S18: the same as СЕМ-1, but the paper must be **more than 10 pages** and the content is **results**.

- **D7:** > 10 pages? **D8:** is the content about results? **D9:** review by the proper commission? **D10:** conditions for recognition met? If not, the activity stays **incomplete**, and further procedure is "to be set by a competent act". No fail, appeal or retake procedure exists.
- **Explicitly NOT prerequisites:** two published papers, international mobility, or all 120 previous ECTS.

### 4.6 Year 3, semester VI: 3rd annual conference (4 ECTS)
**Goal:** a public presentation of the **reviewed paper from СЕМ-2**.

C16–C23 mirror C8–C15 with СЕМ-2 as the input. There is no new minimum page count.

- **D11:** is there a reviewed СЕМ-2 paper? **D12:** was the public presentation held? A пријава plus materials alone does **not** complete the activity.
- **Not the thesis defence.** The defence has different documents, commissions and goals. The two published papers (Art. 43) belong to the defence and are **not** a condition for КОНФ-3.

---

## 5. The three workflows (from the diagrams)

### A.1 Applying to an annual conference (twice a year)
**Lanes:** Раководител, Студент.

1. The раководител **announces** the conference. The announcement goes by e-mail to every student with the obligation **and their mentors**, and **contains the submission deadline**.
2. The student fills in **O11-ГК** and prepares the documents, then submits them.
3. The раководител receives the documents and **checks** them. If there is a problem, the student gets a **notification** and corrects and resubmits (a loop). Receipt continues **in parallel until the deadline**.
4. After the **deadline**, the раководител prepares **O12**, the list of students registered for the conference.
5. O12 is **sent to the школа за докторски студии на УКИМ**.
6. Once the school returns a **date and a representative**, the conference is scheduled.

### A.2 Holding the conference (per candidate, in agenda order)
**Lanes:** Раководител (with the commission), Студент.

1. Call the student according to the published agenda.
2. ~**10-minute** public presentation.
3. Discussion.
4. **Evaluation**, done together with the school member and the candidate's mentor. **Passed?** Yes → записник with **ОСВОЕНИ** ECTS. No → записник with **НЕОСВОЕНИ** ECTS.
5. **More candidates?** Yes → loop to step 1. No → end.

### A.3 Applying to a seminar (winter semester)
**Lanes:** Студент, Ментор.

1. The student writes the paper by the guideline (**min. 5 / 10 pages**).
2. The student fills in **09-ПДС** (the same form as O9-ПДС) and hands in the documentation.
3. The mentor **forms the review commission**. *Note: "the doctoral council must approve the three-member commission."*
4. The commission writes the review. **Comments?** Yes → the student acts on them, corrects the paper and hands it in again (a loop). No → the review is **signed**. End.

---

## 6. Documents and forms

| Document | Created by | Activity | Purpose |
|---|---|---|---|
| **O11-ГК**: application for an annual conference | Student | КОНФ-1/2/3 | Registration |
| **O9-ПДС**: application for a doctoral seminar | Student | СЕМ-1/2 | Registration |
| **O10-СТ**: guideline on layout and content | reference | СЕМ-1/2 | The paper must follow it |
| **O12**: list of students registered for the conference | Раководител | КОНФ | Sent to the school |
| Short paper (literature review) | Student | КОНФ-1 | Basis for the presentation |
| Seminar paper (> 5 / > 10 pages) | Student | СЕМ-1/2 | Reviewed; it is the input to КОНФ-2/3 |
| Presentation | Student | КОНФ-1/2/3 | Public presentation |
| Act appointing the commission | Совет | СЕМ | Appoints the 3 members |
| Рецензија (signed by all 3, validated by the coordinator) | Commission | СЕМ | Goes to the Совет and the досие |
| Seminar записник (faculty practice) | Commission + coordinator | СЕМ | Faculty-specific |
| Conference agenda (date, venue, participants, titles) | Organiser | КОНФ | Public, ≥ 7 days before |
| Conference записник (ОСВОЕНИ / НЕОСВОЕНИ ЕКТС) | Commission | КОНФ | Proof of participation; one copy in the досие |
| Индекс signature (???) | Раководител | all | Uncertain (#10) |

---

## 7. Dependencies between activities

```
КОНФ-1 (II) ──► year-1 60 ECTS ──► Art. 50: may submit a doctoral topic
СЕМ-1 (III) ── reviewed paper ──► КОНФ-2 (IV)
СЕМ-2 (V)   ── reviewed paper ──► КОНФ-3 (VI)
```

The conference in the summer semester (years 2 and 3) requires the reviewed seminar paper from the winter semester. Nothing else in Art. 42 is a prerequisite.

---

## 8. What needs to be built

### 8.1 Data model (new; do not extend V26)
V26's `student_conference_participation` records **external** conferences. The Art. 42 conference is a different concept and needs its own tables and glossary term.

- **`activity_definition`**: one row per Art. 42 activity per programme. Fields: kind (SEMINAR / CONFERENCE), ordinal, semester, ECTS, `min_pages` (5 / 10 / none), `notice_days_min` (7), presentation minutes (~10), and a prerequisite activity. **Seeded, not hardcoded.**
- **`activity_event`**: one concrete conference or seminar round, with its submission deadline, `held_on`, venue, school representative and status lifecycle.
- **`activity_submission`**: the student's O9-ПДС / O11-ГК, with paper and presentation uploads (through `DocumentStorage`), versioning of corrected uploads, and the linked prerequisite submission.
- **Status lookup, allowed transitions and audit**, in the **V2 style**: edges are rows, and the guard reads `app.actor_*`. Do not copy V26's hardcoded trigger.
- **`commission`** and **`commission_member`**: exactly 3 members, with composition rules per kind, plus proposal and approval.
- **Review comments**, per member and per version, plus **signatures** (review or записник) per member.
- **ECTS view** (`doctoral_student_activity_ects`), which feeds the досие.

### 8.2 Database-enforced rules
- PUBLISHED no later than `notice_days_min` before `held_on` (prescribed, Art. 42(4)).
- Page minimum above 5 / 10 (prescribed, Art. 42(2)).
- Prerequisite chain: КОНФ-2 needs a reviewed СЕМ-1, and КОНФ-3 needs a reviewed СЕМ-2 (prescribed).
- Exactly 3 commission members; the conference composition is strict (prescribed).
- REVIEWED needs all 3 signatures **on the latest version**. A new upload resets the signatures.
- A записник outcome needs all 3 signatures.
- One PASSED per student per activity; any number of NOT_PASSED attempts (encoded reading of #11).

### 8.3 Screens
- **Coordinator / раководител** (`/activities/**`): definitions, events and their lifecycle, receive and check submissions (return with a reason, or accept), printable **O12**, scheduling after the school replies, publishing the agenda.
- **Public** (`/conferences`): the published agendas.
- **Student** (`/my/activities`): see the obligations and their state, submit O9-ПДС / O11-ГК with uploads, correct and resubmit, read comments, see earned ECTS.
- **Mentor / Совет**: propose and approve seminar commissions; set up conference commissions.
- **Commission** (`/commission/**`): the seminar review (comments, sign); the conference session (agenda order, PASSED / NOT_PASSED, sign); printable **записник** and **рецензија**.
- **Досие**: activity ECTS shown alongside the existing student file.
- *Suggested:* group the admin screens under a **hamburger admin menu** (корисници / содржина / поставки).

### 8.4 Configurable values (never hardcoded)
ECTS 4 / 3 (total 18), minimum pages 5 / 10, the 7-day notice, the ~10-minute presentation, and the per-event submission deadline.

### 8.5 Out of scope for now
The индекс signature (#10), real e-mail (no mail stack exists, so the A.1 announcement becomes an in-app banner or notice), PDF generation (print CSS instead), joint seminars with other universities (Art. 42(3)), the year-1 preparatory steps, and the thesis defence (Art. 43).

---

## 9. Open points to settle with the professor

These are already filed in `docs/notes/open-regulatory-questions.md`:

- **#4** Is раководител the same as координатор?
- **#9** Who forms and who approves the seminar commission (the Совет vs. the mentor; which council approves)?
- **#10** Is the индекс signature a real step? The author themself marks it (???).
- **#11** What happens after a negative review or a failed presentation? Neither source defines it.
- **#12** Is the „школа за докторски студии“ the Стручен совет (`DOCTORAL_BOARD`)?
- **#13** Must the student's semester be enforced? **It is not stored anywhere today** (`doctoral_student` has only `enrolled_at`), so it is now planned as task A42.0d.
- **#24** **Seminar записник vs. рецензија.** The faculty practice requires both. Is it one signed document or two?
- **#25** **Where the seminar results are presented.** Y2-S3-08 says "at the annual conference". Does СЕМ-1's presentation then happen at КОНФ-2, or at a separate seminar session?
- **#26** **Diagram A.1's „краен рок?“ has no [не] branch.** We read it as "wait until the deadline passes". Can submissions, or corrections, arrive late?
- **#27** **The simplification promised in §2.3.** Which organisational steps (calendar, the O12 round-trip to the school) does the system actually model, and which are just recorded?
