# RC.17: Earned credits and grades, design proposal

> **Status: PROPOSAL, awaiting team approval. Nothing here is implemented.**
> TASKS.md: *"RC.15–RC.17 are modules, not fixes. Don't start them before the design is agreed."*
> Jira PSF-17. Author: Evgenija, 2026-12-13. Comment on the open questions in §9; once they are
> settled, the accepted ones move to `open-regulatory-questions.md` and the slices in §10 become tasks.

---

## 1. Problem

The Правилник makes three later steps depend on credits the student has **earned**:

| Gate | Article | Condition |
|---|---|---|
| Topic application (пријава на тема со предлог-докторски проект) | Art. 50(1) | **60 ECTS**, of which **42** from courses, **≥ 4** from a conference, **14** from research under mentorship |
| Thesis submission (предавање на докторскиот труд) | Art. 62(1) | **154 ECTS** and **two papers** in a reference publication, as first or corresponding author |
| Defence allowed | Art. 43(1) | The same two papers: related to the thesis and published during the studies |
| Re-enrolment | Art. 74(2)–(3) | Subjects or activities not completed are re-enrolled in the next semester, at half the ECTS fee |
| Semester load | Art. 74(1) | At most 30 ECTS enrolled per semester |

Today the schema records only what the student **chose**:
- `student_course_enrolment` (V24) has no grade, no "passed" and no second attempt. Its unique index `sce_application_course_uq` even forbids a second row for the same course.
- The only earned credits planned so far are Art. 42 activities, through Martin's `activity_definition` (V58) and A42.6a's view (PSF-52).
- Research (Art. 40), mobility (Art. 41), publications and international gatherings (Art. 43), thesis work (Art. 44) and recognised credits (Art. 76(5), 84–85) have nowhere to live.

## 2. What the Правилник prescribes: the 180 ECTS plan

From **Прилог 1** (the table Art. 33(3) refers to), cross-checked with Art. 33(2) and 34–44:

| Sem. | Code | Component | ECTS | Article | Kind in this design |
|---|---|---|---|---|---|
| I | 1.1 | Етика во научноистражувачката работа | 3 | 34 | course |
| I | 1.2 | Методологија на научноистражувачка работа | 3 | 34 | course |
| I | 1.3 | Generic elective from the university list | 6 | 34 | course |
| I | 1.4–1.6 | Advanced course of the programme ×3 | 18 | 34 | course |
| II | 2.1–2.2 | Advanced course of the programme ×2 | 12 | 34 | course |
| II | 2.3 | Истражувачка работа под менторство | **14** | 40 | component `RESEARCH` |
| II | 2.4 | Прва годишна конференција | 4 | 42(4) | Art. 42 activity (V58) |
| III | 3.1 | Предлог-докторски проект | **27** | 40, 51–55 | component `PROPOSAL` |
| III | 3.2 | Прв докторски семинар | 3 | 42(2) | Art. 42 activity (V58) |
| IV | 4.1 | Изработка на докторскиот труд | **20** | 44(1) | component `THESIS_WORK` |
| IV | 4.2 | Меѓународна мобилност | **6** | 41 | component `MOBILITY` |
| IV | 4.3 | Втора годишна конференција | 4 | 42(4) | Art. 42 activity (V58) |
| V | 5.1 | Activities for publishing two papers | **20** | 43(2) | component `PUBLICATIONS` |
| V | 5.2 | Active participation at an international gathering | **7** | 43(3) | component `INTL_GATHERING` |
| V | 5.3 | Втор докторски семинар | 3 | 42(2) | Art. 42 activity (V58) |
| VI | 6.1 | Трета годишна конференција | 4 | 42(4) | Art. 42 activity (V58) |
| VI | 6.2 | Одбрана на докторскиот труд | **26** | 44(1), 70 | component `DEFENCE` |
| | | **Total** | **180** | 33(1) | |

Two arithmetic facts drive the design:
- **Art. 50's minimums add up to exactly 60** (42 + 4 + 14). In practice the gate means *every course, the first conference and the research report*.
- **Art. 62's 154 is exactly 180 − 26**: everything except the defence. The thesis-submission gate therefore needs every non-defence component, including the proposal (27) and the thesis work (20).

## 3. Design principles (from `conventions.md`)

1. **No legal number in code** (rule 4). The plan, its ECTS and the gate thresholds are rows per `study_program`, seeded with the Прилог 1 defaults, exactly as V58 does for `activity_definition`.
2. **No hardcoded role** (rule 2). Who may confirm a credit is a table keyed on role, as V2/V60 do, not an `IF role = 'MENTOR'`.
3. **Each source keeps its own record; the ledger is a view.** A credit is always explained by its source: a graded course attempt, a PASSED Art. 42 submission, an approved component, a recognition decision. A single view unions them. A materialised table is not proposed (see §8).
4. **ECTS are snapshotted when the credit is earned.** If a programme later edits `course.ects` or `activity_definition.ects`, credits already earned do not change.
5. **The досие is the anchor.** Credits belong to `doctoral_student`, not to `application`. `student_course_enrolment` is keyed on `application_id` (V24); the link is `doctoral_student.application_id` (V6, unique).
6. **Gates are computed now and enforced later.** The modules that consume them (topic application Art. 50–55, thesis submission Art. 62) do not exist yet. Until they do, the gates are shown in the досие and nothing is blocked.

## 4. Proposed schema

### 4.1 The programme's credit plan (data, not code)

```sql
-- One row per non-course, non-Art. 42 component of Прилог 1, per programme.
study_component (
    id                BIGINT PK,
    study_program_id  BIGINT NOT NULL → study_program ON DELETE CASCADE,
    category          VARCHAR(16) NOT NULL,   -- RESEARCH | PROPOSAL | THESIS_WORK | MOBILITY
                                              -- | PUBLICATIONS | INTL_GATHERING | DEFENCE
    code              VARCHAR(16) NOT NULL,   -- '2.3', '3.1' … as Прилог 1 numbers them
    semester          SMALLINT    NOT NULL CHECK (1..6),
    ects              NUMERIC(4,1) NOT NULL CHECK (> 0),
    article           VARCHAR(32) NOT NULL,   -- 'чл. 40', shown on screens and in the уверение
    UNIQUE (study_program_id, category), UNIQUE (study_program_id, code)
)

-- The two gates, per programme (rule 4).
study_program_credit_gate (
    study_program_id  BIGINT → study_program ON DELETE CASCADE,
    gate              VARCHAR(24) NOT NULL,   -- TOPIC_APPLICATION (чл. 50) | THESIS_SUBMISSION (чл. 62)
    min_total         NUMERIC(5,1) NOT NULL,  -- 60 | 154
    min_courses       NUMERIC(5,1),           -- 42 | NULL
    min_conference    NUMERIC(5,1),           -- 4  | NULL
    min_research      NUMERIC(5,1),           -- 14 | NULL
    min_publications  SMALLINT,               -- NULL | 2
    PRIMARY KEY (study_program_id, gate)
)
```

A defaults trigger seeds both for a new programme, like Martin's `study_program_activity_defaults_tg`, and the migration back-fills existing programmes.

A check view `study_program_credit_plan_total` adds courses (by the V41 subject rules), `activity_definition` and `study_component`. It flags a programme whose plan is not 180 (Art. 33(1): *"најмалку 180"*). It is a warning, not a constraint.

### 4.2 Courses: grades and attempts (Art. 74(2))

> **Built as V82 (RC.17b, Jira PSF-17).** Differences from the sketch below, each for a reason:
> - `course_attempt_passed_ck` ties the grade and the ECTS to PASSED **separately**. As sketched,
>   `(outcome = 'PASSED') = (grade IS NOT NULL AND ects_earned IS NOT NULL)` accepts a
>   NOT_COMPLETED attempt that carries a grade, because `true AND false` equals `outcome = 'PASSED'`.
> - The guard sets `attempt_no`, `study_semester` (the subject's semester, then the student's
>   current one), the `decided_*` stamp and the ECTS snapshot. None is trusted from the caller.
> - No `academic_year` (the semester of study and `decided_at` place an attempt) and no
>   `reenrolment_fee_half` (it is exactly `attempt_no > 1`).
> - Who records is a row in V81's `student_record_keeper` (`COURSE_RESULT`), shared with payments.
> - `course_attempt_one_pass_uq` is not needed: an attempt follows only a NOT_COMPLETED one, and
>   a decided attempt is frozen.
> - A student `ON_HOLD` may be attempted (Art. 78(2)). Q1, Q2, Q15, Q18 as encoded:
>   `open-regulatory-questions.md` #29.

```sql
course_attempt (
    id                     BIGINT PK,
    enrolment_id           BIGINT NOT NULL → student_course_enrolment ON DELETE RESTRICT,
    attempt_no             SMALLINT NOT NULL CHECK (>= 1),
    study_semester         SMALLINT NOT NULL CHECK (1..6),  -- the semester of study the attempt
                                                            -- runs in; a re-enrolment is the next one
    academic_year          VARCHAR(9) NOT NULL,             -- same format check as V24/V26
    outcome                VARCHAR(16) NOT NULL DEFAULT 'ENROLLED',
                                                -- ENROLLED | PASSED | NOT_COMPLETED
    grade                  SMALLINT,            -- 6..10 when PASSED, NULL otherwise (Q2)
    ects_earned            NUMERIC(4,2),        -- snapshot of course.ects when PASSED
    reenrolment_fee_half   BOOLEAN NOT NULL DEFAULT false,   -- чл. 74(3), recorded only (Q9)
    decided_by             VARCHAR(255), decided_at TIMESTAMPTZ,
    record_ref             VARCHAR(255),        -- записник / индекс reference
    UNIQUE (enrolment_id, attempt_no),
    CHECK ((outcome = 'PASSED') = (grade IS NOT NULL AND ects_earned IS NOT NULL)),
    CHECK (attempt_no = 1 OR reenrolment_fee_half)
)
-- At most one PASSED attempt per enrolment, and nothing after it.
CREATE UNIQUE INDEX course_attempt_one_pass_uq ON course_attempt (enrolment_id) WHERE outcome = 'PASSED';
```

**Why a separate table rather than a second `student_course_enrolment` row:**
- `sce_application_course_uq` forbids a second row.
- V44 freezes signed rows after ENROLLED.
- `sce_semester_ck` allows only semesters 1–2, while a re-enrolled semester-II course runs in semester III.

The enrolment stays *the student's choice of a subject*. The attempt is *what happened to it in a given semester*.

Guards (triggers, each tested by name):
- `course_attempt_requires_signed_enrolment`: only a signed (`signed_at IS NOT NULL`) enrolment of an `ENROLLED_DOCTORAL` student can be attempted.
- `course_attempt_sequence`: attempt *n + 1* exists only after attempt *n* is `NOT_COMPLETED`, and runs in a later `study_semester`.
- `course_attempt_outcome_frozen`: a decided attempt (`PASSED` / `NOT_COMPLETED`) is immutable except through `app.admin_override` with a reason (the V49 pattern).
- **Who records outcomes:** an `course_attempt_recorder (role)` table, seeded with `ADMIN_OFFICE`. The служба keeps the матична книга (Art. 89, RC.11), and professors may have no account (E3). See Q1.

### 4.3 The other components (Art. 40, 41, 43, 44)

```sql
component_credit (
    id                   BIGINT PK,
    doctoral_student_id  BIGINT NOT NULL → doctoral_student ON DELETE RESTRICT,
    study_component_id   BIGINT NOT NULL → study_component,
    status               VARCHAR(16) NOT NULL → component_credit_status,
                         -- SUBMITTED → MENTOR_APPROVED → CONFIRMED ; RETURNED → SUBMITTED
    ects_earned          NUMERIC(4,1),        -- snapshot, set on CONFIRMED
    report_document_id   BIGINT,              -- the student's report (чл. 40, 41(3), 43(3), 44(2))
    evidence_document_id BIGINT,              -- host letter (41(4)), certificate (43(3))
    decision_ref         VARCHAR(255),        -- council decision where one is required
    created_at, updated_at
)
CREATE UNIQUE INDEX component_credit_one_live_uq ON component_credit (doctoral_student_id, study_component_id)
    WHERE status <> 'RETURNED';
-- V2-style, so who approves is data:
component_credit_allowed_transition (category, from_status, to_status, actor_role)
component_credit_status_change      (audit, as every status machine has)
```

Who approves what, per the articles. These are the seeded edges; each can be changed by data.

| Component | Student submits | Mentor approves | Final confirmation | Source |
|---|---|---|---|---|
| `RESEARCH` 14 | written report | **signs** it | ADMIN_OFFICE records it (Q5) | Art. 40 |
| `THESIS_WORK` 20 | валоризација report | **approves** | ADMIN_OFFICE records (Q5) | Art. 44(2) |
| `MOBILITY` 6 | report + host's proof | **approves** (and gave **prior consent**) | **adopted by the "Совет за докторски студии"** (Q6) | Art. 41(1), (3), (4) |
| `INTL_GATHERING` 7 | certificate + report | **signs** | ADMIN_OFFICE records (Q5) | Art. 43(3) |
| `PUBLICATIONS` 20 | from the publication register (§4.4) | confirms the papers relate to the thesis | `SP_COUNCIL` (it "ќе дозволи одбрана", 43(1)) | Art. 43(1)–(2) |
| `PROPOSAL` 27 | – | – | when the предлог-проект is accepted (Art. 51–55, not built) | Q7 |
| `DEFENCE` 26 | – | – | out of scope (Art. 63–70) | – |

Mobility gets one extra small table, because Art. 41 has rules of its own:

```sql
mobility_stay (
    component_credit_id  BIGINT PK → component_credit,
    host_institution     VARCHAR(300) NOT NULL, host_country VARCHAR(2) NOT NULL,
    stay_from DATE NOT NULL, stay_to DATE NOT NULL,
    mentor_consent_by    VARCHAR(255) NOT NULL, mentor_consent_at TIMESTAMPTZ NOT NULL,
    CHECK (stay_to - stay_from >= 6),                       -- "најмалку еднонеделен" (Q8)
    CHECK (mentor_consent_at::date <= stay_from)            -- "претходна согласност", 41(1)
)
```

### 4.4 Publications register (Art. 43(1), 62(1))

```sql
publication (
    id                   BIGINT PK,
    doctoral_student_id  BIGINT NOT NULL → doctoral_student,
    title                VARCHAR(500) NOT NULL,
    venue                VARCHAR(500) NOT NULL,
    published_on         DATE NOT NULL,
    doi_or_url           VARCHAR(500),
    authorship           VARCHAR(16) NOT NULL CHECK (IN ('FIRST_AUTHOR','CORRESPONDING','CO_AUTHOR')),
    reference_publication BOOLEAN,          -- NULL = not yet judged; judged per Law Art. 136(18)(5) (Q4)
    related_to_thesis    BOOLEAN,           -- confirmed by the mentor
    evidence_document_id BIGINT
)
-- view: qualifying = authorship IN (FIRST_AUTHOR, CORRESPONDING) AND reference_publication
--       AND related_to_thesis AND published_on >= doctoral_student.enrolled_at::date
```

`PUBLICATIONS` (20 ECTS) is confirmed as one component once **two qualifying** papers exist (Q3). The Art. 62 gate counts qualifying papers directly, so it does not depend on the 20 ECTS being confirmed first.

V26's `student_conference_participation` is narrative inside the annual report, not a credit source. It is not reused; an `INTL_GATHERING` credit may cite it (Q10).

### 4.5 Recognised credits (Art. 76(5), 84–85)

```sql
recognised_credit (
    id                   BIGINT PK,
    doctoral_student_id  BIGINT NOT NULL → doctoral_student,
    original_title       VARCHAR(500) NOT NULL,     -- "со изворниот наслов", 85(2)
    original_institution VARCHAR(300) NOT NULL,
    ects                 NUMERIC(4,1) NOT NULL CHECK (> 0),
    grade                SMALLINT,                   -- 85(3) puts grades in the уверение
    counts_as_course_id    BIGINT → course,          -- 85(4): the council decides how it counts;
    counts_as_component_id BIGINT → study_component, -- exactly one of the two, or neither (Q11)
    decision_ref         VARCHAR(255) NOT NULL,      -- решение на советот, 84(1)–(2), 76(5)
    decided_by, decided_at
)
```

### 4.6 The ledger and the gates (views)

```sql
-- One row per earned credit, whatever its source.
CREATE VIEW doctoral_student_earned_credit AS
    SELECT student, 'COURSE'      AS source, attempt.id,   'COURSES'   AS category, ects_earned, decided_at …  -- PASSED attempts
    UNION ALL SELECT … FROM doctoral_student_activity_ects …  -- A42.6a (PSF-52): SEMINAR / CONFERENCE
    UNION ALL SELECT … FROM component_credit WHERE status = 'CONFIRMED'
    UNION ALL SELECT … FROM recognised_credit;

-- Per student and gate: what is earned against the programme's thresholds.
CREATE VIEW doctoral_student_credit_gate AS
    SELECT student, gate, total, courses, conference, research, qualifying_publications,
           (total >= min_total AND courses >= COALESCE(min_courses,0) AND …) AS met
      FROM … JOIN study_program_credit_gate …;
```

**A42.6a is the first slice of this ledger.** To keep the two compatible, PSF-52 should:
- expose `(doctoral_student_id, activity_submission_id, kind, ects, passed_at)`;
- snapshot the ECTS on PASSED, or document that it joins the definition live (Q12).

### 4.7 Relationships

```mermaid
erDiagram
    study_program ||--o{ study_component : "plan (Прилог 1)"
    study_program ||--o{ study_program_credit_gate : "чл. 50, 62 thresholds"
    study_program ||--o{ activity_definition : "чл. 42 (V58)"
    application ||--|| doctoral_student : "V6"
    application ||--o{ student_course_enrolment : "chosen subjects (V24)"
    student_course_enrolment ||--o{ course_attempt : "чл. 74(2) attempts"
    course ||--o{ student_course_enrolment : ""
    doctoral_student ||--o{ component_credit : "чл. 40, 41, 43, 44"
    study_component ||--o{ component_credit : ""
    component_credit ||--o| mobility_stay : "чл. 41"
    doctoral_student ||--o{ publication : "чл. 43(1), 62"
    doctoral_student ||--o{ recognised_credit : "чл. 76(5), 84-85"
    doctoral_student ||--o{ activity_submission : "чл. 42 (V60)"
```

## 5. Requirements

| # | Requirement | Article | Enforced by |
|---|---|---|---|
| R1 | Each programme has a credit plan and two gates, seeded with the Прилог 1 defaults and editable as data | 33, Прилог 1; rule 4 | `study_component`, `study_program_credit_gate`, defaults trigger |
| R2 | A course is earned only through a PASSED attempt of a signed enrolment, with a grade | 37(2), 72, 85(3) | `course_attempt` + guards |
| R3 | A course not completed is re-enrolled in a later semester as a new attempt, marked for the half fee | 74(2)–(3) | `course_attempt_sequence` |
| R4 | One pass per course; a decided outcome is frozen except by an override with a reason | 72; the V49 pattern | partial unique + frozen trigger |
| R5 | Research, thesis work and international-gathering credits need the student's report approved or signed by the mentor | 40, 43(3), 44(2) | `component_credit` transitions |
| R6 | Mobility needs prior mentor consent, at least a one-week stay abroad, proof from the host, and adoption by the council | 41 | `mobility_stay` checks + transitions |
| R7 | Two qualifying papers (first or corresponding author, reference publication, related to the thesis, published during the studies) | 43(1), 62(1) | `publication` + qualifying view |
| R8 | Recognised credits keep the original title and the council's decision, and say what they count as | 76(5), 84–85 | `recognised_credit` |
| R9 | One ledger answers "what has this student earned, and from where" | 50, 62 | `doctoral_student_earned_credit` |
| R10 | The Art. 50 and Art. 62 gates are computed per student against the programme's thresholds | 50(1), 62(1) | `doctoral_student_credit_gate` |
| R11 | The досие shows earned credits by category and both gates; the student sees their own | – | `StudentStatusController`, `/my/...` (after A42.6b) |
| R12 | Every new constraint and trigger is named by a SQL test (the H.3b ratchet) | conventions | `V<n>_*_tests.sql` |
| R13 | At most 30 ECTS enrolled per semester | 74(1) | **deferred**: needs the student's semester (A42.0d) |

## 6. Dependencies and interactions

| With | Interaction |
|---|---|
| **A42.6a / PSF-52** (`doctoral_student_activity_ects`) | The ledger's first source. Agree its columns (§4.6) before PSF-52 is written. |
| **A42.0d** (current semester) | R13 and "re-enrol in the *next* semester" need the student's semester. Until then `study_semester` is entered by hand on the attempt. |
| **RC.15** (V35 status lifecycle) | Only an `ENROLLED_DOCTORAL` student earns credits. During мирување nothing is earned. After престанок the ledger is frozen; a re-admitted student gets `recognised_credit` rows (76(5)). |
| **RC.13 / RC.13b** (V44 freeze, the молба) | A changed subject is a new enrolment. RC.13b (V63, PR #13) carries out a drop by withdrawing the signature and deleting the enrolment row, so how a dropped subject's attempts survive is open: Q15. |
| **RC.16** (mentor change) | Art. 48(6): an accepted proposal can be lost when the mentor changes. A `PROPOSAL` credit would then be revoked (Q7). |
| **Topic module (Art. 50–55)** and **thesis module (Art. 62–70)** | Not built. They will consume `doctoral_student_credit_gate` as their guard. |
| **Vanesa's notifications (V55–V56)** | Optional: notify the student and the mentor when a gate becomes met. |

## 7. Out of scope

- Payments and fees (Art. 88): only the half-fee flag of 74(3) is recorded.
- The defence and its 26 ECTS (Art. 63–70).
- Arts doctorates (43(4), 62 third indent): FINKI has none.
- The уверение and the диплома (Art. 72–73) as documents. The ledger provides their data.

## 8. Alternatives considered

| Option | Why not, for now |
|---|---|
| **A materialised `earned_credit` table** filled by triggers from every source | Two copies of the truth, and every source change needs a sync trigger. The volumes are tiny (~180 ECTS per student). A view stays correct by construction. Revisit if a gate must be enforced inside a hot trigger. |
| **Grade and `passed` columns on `student_course_enrolment`** | Cannot express a second attempt (the unique index, `sce_semester_ck`, the V44 freeze). |
| **One generic `credit` table for every source** | Loses each article's own rules (mobility dates, publication authorship, recognition decisions) or turns them into nullable soup. |
| **Hardcoded 60/42/4/14/154/2 in the gate view** | Breaks rule 4; a programme whose совет adopts another structure (Art. 36) would need a migration. |

## 9. Open questions for the team and the professor

Q1–Q14 each come with a **proposed reversible assumption**, so implementation can start once the team agrees. Q15–Q18 were found when this proposal was reviewed. They list the **options without choosing one**, because each depends on a requirement that is not settled yet.

| # | Question | Proposed assumption |
|---|---|---|
| Q1 | **Who records a course grade?** The teacher, the mentor or the служба? | `ADMIN_OFFICE`, from the signed записник/индекс (Art. 89, as RC.11). Stored as a role row, so moving it to the teacher later is data. |
| Q2 | **Grade scale.** The Правилник is silent. | The national 5–10 scale: 6–10 pass and 5 fail, so a fail is recorded as `NOT_COMPLETED` without a grade. Checked as `grade BETWEEN 6 AND 10`. |
| Q3 | **Are the 20 ECTS for publications split** (10 per paper), or awarded only for both? Art. 43(2) says *"вкупно"*. | All or nothing, on the second qualifying paper. |
| Q4 | **Who decides a "reference publication"** (Law Art. 136(18)(5)) and "related to the thesis"? | The mentor confirms the relation; `SP_COUNCIL` confirms the reference status when it confirms `PUBLICATIONS`. |
| Q5 | **Is there a step after the mentor** for research, thesis-work and international-gathering credits, or does the mentor's signature itself earn them? | `ADMIN_OFFICE` records the signed report into the досие (two steps). Making the mentor's approval final is one transition row less. |
| Q6 | **Which body adopts the mobility report?** Art. 41(3) says *"Советот за докторски студии"*. Is that the Стручен совет (`DOCTORAL_BOARD`) or the совет на студиската програма (`SP_COUNCIL`)? Related to #12. | `DOCTORAL_BOARD`, read literally. |
| Q7 | **When are the 27 ECTS of the proposal earned?** On submission (Art. 40, *"поднесување"*) or on acceptance (Art. 55)? What if Art. 48(6) later voids it? | On acceptance, recorded by `ADMIN_OFFICE` with the decision reference until the topic module exists; revocable by `SP_COUNCIL` with a reason. |
| Q8 | **"Најмалку еднонеделен престој"**: 7 calendar days, or 5 working days? | 7 calendar days, inclusive (`stay_to - stay_from >= 6`). |
| Q9 | **Does a re-enrolled subject count toward the 30 ECTS cap of Art. 74(1)?** And does the half fee apply to activities too (*"предмети/активности"*)? | It counts. The fee is recorded only, for courses; an Art. 42 retake already exists as a new submission (#11). |
| Q10 | **May V26's conference participation serve as evidence for `INTL_GATHERING`?** | Yes, as an optional link, never as the credit itself. |
| Q11 | **Recognised credits with no equivalent** (85(4)): do they count toward the 180 or the 60? | They count toward the total only, not toward a category minimum, unless mapped to a course or component. |
| Q12 | **Snapshot or live ECTS** for Art. 42 activities in A42.6a? | Snapshot on PASSED, as every other source here does. Needs agreement with the PSF-52 scope (an extra column on `activity_submission`, or computed at PASSED). |
| Q13 | **Must the gates block** (a DB guard on the future topic or thesis tables), or only inform the совет? | Block, once those modules exist; until then, informational. |
| Q14 | **Art. 50 reads "по остварени 60"**: are all 60 needed, or only the three minimums? They are the same today (42 + 4 + 14 = 60), but a programme could change its plan. | Check both: the total and each minimum. |
| Q15 | **How do a dropped subject's attempts survive the RC.13b drop?** In PR #13, an approved молба drops a subject by withdrawing its signature (V63, `enforce_no_unsign_after_enrollment`), and `SubjectEnrolmentServiceImpl` then deletes the unsigned enrolment row. With `course_attempt.enrolment_id … ON DELETE RESTRICT` (§4.2), that drop is refused for any subject that has an attempt. The history §6 promises could not stay either way. `course_attempt_requires_signed_enrolment` checks the signature only when the attempt is created, so a later withdrawal would also leave an attempted enrolment unsigned. A related requirement question: may a молба (Art. 37(3)) replace a subject that was not completed, or must it be re-enrolled (Art. 74(2))? | **Not decided.** Options: **(a)** key `course_attempt` on the student and course, `(application_id, course_id)`, not on the enrolment row, so the history outlives the row. **(b)** Keep the enrolment row and mark it dropped (for example `dropped_at`) instead of deleting it. This changes how V63 carries out a drop, and the service. **(c)** Refuse to drop a subject that has any attempt. This is the smallest change, but it answers the Art. 37 / 74 question by default. Each option needs Martin's agreement (V63) and a guard against withdrawing the signature of an attempted enrolment. |
| Q16 | **`component_credit` statuses and the one-live-credit rule.** `component_credit_one_live_uq` (§4.3) skips `RETURNED` rows, but `RETURNED → SUBMITTED` reuses the same row. So a second credit can be created while the first is returned, and the first one's resubmission then fails on the index. There is also no terminal state for a credit that is refused or later withdrawn, which Q7 assumes for `PROPOSAL` (Art. 48(6)). | **Not decided.** Options: **(a)** `RETURNED` stays live and resubmittable. Add terminal states (for example `REJECTED`, `REVOKED`) and exclude only those from the index. **(b)** `RETURNED` is terminal: a resubmission is a new row, and the `RETURNED → SUBMITTED` edge is dropped. Which terminal states exist, and who may revoke, follow from Q5–Q7. |
| Q17 | **Calendar dates taken from timestamps.** `mentor_consent_at::date` (the `mobility_stay` CHECK, §4.3) and `enrolled_at::date` (the qualifying-publication view, §4.4) depend on the database session's `TimeZone`. A consent signed at 00:30 in Skopje can read as the day before, and the result can differ between connections. A related requirement question: does "published during the studies" (Art. 43(1)) start at `enrolled_at`, or at the конкурс's `teaching_starts_on`? | **Not decided.** Options: **(a)** convert with an explicit zone, `(x AT TIME ZONE 'Europe/Skopje')::date`. No migration does this yet, so it would set a project-wide rule. **(b)** Store the consent as a `DATE`, the date on the signed form, instead of a timestamp. **(c)** Compare timestamps directly, for example consent before the local midnight that starts `stay_from`. |
| Q18 | **Who creates a course's first attempt, and when?** §4.2 says when attempt *n + 1* may exist, but not attempt 1. It also does not say what happens to students already enrolled when the migration runs. | **Not decided.** Options: **(a)** a trigger creates one `ENROLLED` attempt per signed subject when the student becomes `ENROLLED_DOCTORAL`, with `study_semester` and `academic_year` taken from the enrolment. **(b)** The recorder (Q1) creates it when the first outcome is entered. **(c)** It is created when the semester starts, which needs A42.0d. For (a) and (c) the migration would also back-fill current students; (b) needs no back-fill. |

## 10. Proposed slices, after approval

Claim each migration number in the group chat when the slice starts. The next free number is V65 at the time of writing, but slice 8 will take several.

| Slice | Content | Size | Needs |
|---|---|---|---|
| RC.17a | `study_component`, `study_program_credit_gate`, defaults trigger, plan-total check view, tests | S | Q14 |
| RC.17b | `course_attempt` + guards + recorder role; ADMIN_OFFICE screen to record outcomes; досие list | M | Q1, Q2, Q15, Q18 |
| RC.17c | `component_credit` + transitions + `mobility_stay`; student, mentor and office screens | L | Q5, Q6, Q8, Q16, Q17 |
| RC.17d | `publication` + qualifying view; student and mentor screens | M | Q3, Q4, Q17 |
| RC.17e | `recognised_credit`; SP_COUNCIL screen | S | Q11 |
| RC.17f | Ledger and gate views; досие and `/my` display (after A42.6a/b) | M | A42.6a, Q12 |
| RC.17g | Art. 74(1) 30 ECTS cap and the automatic "next semester" | S | A42.0d |

Each slice ships with its `V<n>_*_tests.sql` (the ratchet), a `@WebMvcTest` per controller, and strings in all three bundles.

**Schedule.** The PSF-17 due date (2026-12-14) is realistic for **this proposal only**. The implementation is size L across ~7 slices, competes with the slice 8 chain (PSF-38…53, due Dec 17–21), and depends on A42.6a and A42.0d. Proposal: move the implementation to a new Jira task (or sub-tasks per slice), scheduled after slice 8.
