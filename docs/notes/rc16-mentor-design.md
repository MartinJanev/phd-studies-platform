# RC.16: Mentor appointment, change and comentor, design proposal

> **Status: PROPOSAL, awaiting team approval. Nothing here is implemented.**
> TASKS.md: *"RC.15–RC.17 are modules, not fixes. Don't start them before the design is agreed."*
> Jira PSF-16. Author: Martin, 2026-12-17. Comment on the open questions in §8; once they are
> settled, the accepted ones move to `open-regulatory-questions.md` and the slices in §9 become tasks.

---

## 1. Problem

Today a doctoral student's mentor **is** `application.proposed_mentor_id`: the mentor the candidate
proposed when applying, who gave the INITIAL and FINAL consents (Art. 31, V3, V43). Nothing can
change it after enrolment, there is no comentor, and no act of the совет appoints anyone.

The Правилник expects all three:

| What | Article | Text |
|---|---|---|
| The совет **appoints** the mentor and comentor, and **decides on a change** | 11(1) | *„назначува ментор/коментор; одлучува за промена на ментор/коментор“* |
| A comentor, on the joint proposal of student and mentor, from another programme or another university | 47(2) | *„По предлог на студентот и менторот, советот … може да му назначи коментор“* |
| A comentor from elsewhere meets the mentor conditions; for one from abroad the совет decides that | 47(3) | |
| The comentor assists, following the mentor's guidance | 47(4) | |
| **At most 3 students per comentor** | 47(5) | *„Коменторот може да води најмногу 3 студенти.“* |
| A change may be requested by the mentor and student together, the mentor alone, or the student alone | 48(1)–(2) | |
| The совет approves or refuses; on approval the student chooses a new mentor from the list, and the совет confirms the choice **if the new mentor consents in writing** | 48(3), 48(5) | |
| In a dispute the совет establishes the reasons first | 48(4) | |
| A student-requested change after an **accepted предлог-докторски проект** loses the right to defend it, unless both mentors consent | 48(6)–(7) | |
| The совет changes the mentor **ex officio** when the mentor is unable to act, or absent for more than 6 months | 48(8) | |
| On a hold longer than two semesters, the совет may let the mentor take a new student in the held student's place; on return the student gets another mentor, or waits | 77(5)–(6) | |
| The same applies to an interruption | 79(2) | |

## 2. Who reads "the mentor" today

A change of mentor is only correct if every place that asks *"who is this student's mentor"* asks
the same new question. These read `proposed_mentor_id` **after enrolment**, so they must be rewired:

| Where | What it decides | Migration / class |
|---|---|---|
| `doctoral_student_full` | The досие's mentor | V6 view |
| `mentor_report` guard | Who files the yearly report (Art. 47(1)) | V54; its header already says *"the one place that has to learn about it"* |
| `mentor_places_taken()` | A mentor's occupied places per конкурс | V64, V65, V75 |
| Subject change on commit | Which mentor signs an approved молба | V67, V69 |
| Commission composition | The mentor member of a seminar/conference commission | V77 |
| `preparation_share_tg` | Who receives first-semester material | V80 |
| Java | Mentor screens, reports, Art. 42 intake, e-mails, homepage | `MentorReportServiceImpl`, `AnnualReportServiceImpl`, `SubjectEnrolmentServiceImpl`, `SubjectChangeRequestServiceImpl`, `CommissionServiceImpl`, `ActivityEventServiceImpl`, `ActivitySubmissionServiceImpl`, `ActivityMailServiceImpl`, `DoctoralStudentRepository`, `DoctoralAnnualReportRepository`, `PreparationRepository`, `HomeRepository` |

These read it **during admission** and stay as they are, since there it really is the proposal:
`MentorServiceImpl`, `AdmissionListServiceImpl`, `CandidateApplicationServiceImpl`,
`ApplicationRepository`, the V64/V65 capacity triggers on `application`, and the consents (V3, V43).

## 3. Design principles (from `conventions.md`)

1. **The appointment is a record, the proposal stays history.** `proposed_mentor_id` keeps
   meaning "proposed at admission" and is never rewritten. Who mentors the student now is a
   separate, dated record.
2. **One question, one answer.** Every post-enrolment reader asks one function,
   `current_mentor_id(student)`, so a change is one row and cannot be half-applied.
3. **Who decides is data** (rule 2). The change request is a V2-style status machine:
   `mentor_change_allowed_transition` keyed on role, the guard reads `app.actor_role`.
   **Not** V26's hardcoded trigger.
4. **Nothing is back-dated by hand.** The migration back-fills one appointment per enrolled
   student from `proposed_mentor_id`, dated `enrolled_at`, citing the admission as its decision.

## 4. Proposed schema

### 4.1 Appointments (Art. 11, 47(2)–(5))

```sql
student_mentor (
    id                  BIGINT PK,
    doctoral_student_id BIGINT NOT NULL → doctoral_student ON DELETE RESTRICT,
    role                VARCHAR(9)  NOT NULL CHECK (role IN ('MENTOR', 'COMENTOR')),
    mentor_id           BIGINT      → mentor,          -- one of ours (Табела 8.1, V57)
    external_name       VARCHAR(255),                  -- a comentor from another university (47(2))
    external_institution VARCHAR(300),
    external_country    CHAR(2),
    conditions_decision VARCHAR(255),                  -- 47(3): the совет's decision that an
                                                       -- external comentor meets the conditions
    appointed_on        DATE        NOT NULL,
    decision_ref        VARCHAR(255) NOT NULL,         -- the совет's решение; 'admission' for the back-fill
    ended_on            DATE,
    end_reason          VARCHAR(16) CHECK (end_reason IN ('CHANGED', 'STUDENT_ENDED', 'RELEASED')),
    recorded_by, recorded_role, recorded_at,
    CHECK ((mentor_id IS NULL) <> (external_name IS NULL)),       -- ours or external, not both
    CHECK (role = 'COMENTOR' OR mentor_id IS NOT NULL),            -- a mentor is always ours (Art. 45)
    CHECK (external_name IS NULL OR conditions_decision IS NOT NULL),
    CHECK ((ended_on IS NULL) = (end_reason IS NULL) AND (ended_on IS NULL OR ended_on >= appointed_on))
)
-- One current mentor per student, and (Q4) at most one current comentor.
CREATE UNIQUE INDEX student_mentor_current_uq ON student_mentor (doctoral_student_id, role) WHERE ended_on IS NULL;

current_mentor_id(p_student BIGINT) RETURNS BIGINT  -- the open MENTOR row; STABLE, used everywhere in §2
```

Guards (triggers, each named by a test):
- `student_mentor_comentor_cap`: at most **3** current COMENTOR rows per `mentor_id` (47(5)). The
  number is a column on `study_program` (rule 4), seeded 3. It locks the mentor row `FOR NO KEY
  UPDATE` to serialise two appointments (the V65 pattern).
- `student_mentor_appointer`: only `SP_COUNCIL` (a row in an appointer table) inserts or ends an
  appointment; the back-fill runs before the guard exists.
- `student_mentor_frozen`: an appointment is never edited, only ended. A correction needs
  `app.admin_override`.
- A comentor is not the student's current mentor.

### 4.2 The change request (Art. 48)

```sql
mentor_change_request (
    id                  BIGINT PK,
    doctoral_student_id BIGINT NOT NULL → doctoral_student,
    requested_by        VARCHAR(16) NOT NULL CHECK (requested_by IN ('STUDENT', 'MENTOR', 'BOTH', 'EX_OFFICIO')),
    reason              TEXT NOT NULL,                     -- 48(4): the совет establishes the reasons
    status              VARCHAR(16) NOT NULL → mentor_change_status,
        -- SUBMITTED → APPROVED → CONFIRMED   (48(3), 48(5): approve, then confirm the new mentor)
        -- SUBMITTED → REFUSED                (48(5))
        -- SUBMITTED | APPROVED → WITHDRAWN   (by the requester)
    new_mentor_id       BIGINT → mentor,                   -- chosen after APPROVED
    new_mentor_consent_document_id BIGINT,                 -- 48(3): written consent of the new mentor
    keeps_accepted_proposal BOOLEAN,                       -- 48(6)–(7), recorded until the topic module exists
    decision_ref, decided_at, decided_by …
)
mentor_change_allowed_transition (from_status, to_status, actor_role, requested_by)  -- V2 style
mentor_change_status_change                                                           -- audit, as V2
CREATE UNIQUE INDEX mentor_change_one_open_uq ON mentor_change_request (doctoral_student_id)
    WHERE status IN ('SUBMITTED', 'APPROVED');
```

CONFIRMED is where the change happens. In the same transaction the guard ends the old
`student_mentor` row (`CHANGED`) and opens the new one. The new mentor must be on the
programme's list with a free place (Art. 46(2), Q2), and the consent document must exist.

`EX_OFFICIO` (48(8)) is a request created by `SP_COUNCIL` itself. The reason names the inability
or the absence; the system does not measure the six months.

### 4.3 A place released during a hold (Art. 77(5)–(6), 79(2))

The smallest model is one more end reason. `RELEASED` ends the mentor's appointment by a
совет decision while the student is `ON_HOLD` for more than two semesters (or `INTERRUPTED`).
`mentor_places_taken()` already stops counting an ended student (V75). It would also stop
counting a student whose MENTOR appointment is `RELEASED`. On return, the student either gets a
new mentor through a change request, or is appointed the same mentor again once a place is free.
A student who is studying must have a current mentor (`student_mentor_required`), checked when
the status returns to `ENROLLED_DOCTORAL`.

### 4.4 Relationships

```mermaid
erDiagram
    application ||--|| doctoral_student : "V6"
    application }o--|| mentor : "proposed_mentor_id (admission, unchanged)"
    doctoral_student ||--o{ student_mentor : "appointments, dated"
    mentor ||--o{ student_mentor : "MENTOR / COMENTOR"
    doctoral_student ||--o{ mentor_change_request : "Art. 48"
    mentor_change_request }o--o| mentor : "new mentor"
```

## 5. Requirements

| # | Requirement | Article | Enforced by |
|---|---|---|---|
| R1 | Every enrolled student has exactly one current mentor, appointed by a decision | 11, 31 | back-fill, `student_mentor_current_uq`, `student_mentor_required` |
| R2 | Every post-enrolment reader asks the same function | – | `current_mentor_id()`, §2 rewiring |
| R3 | A comentor is proposed jointly, appointed by the совет, and is ours or an external person whose conditions the совет confirmed | 47(2)–(3) | `student_mentor` checks |
| R4 | A comentor leads at most 3 students | 47(5) | `student_mentor_comentor_cap` |
| R5 | A change is requested by the student, the mentor, both, or ex officio; the совет approves or refuses | 48(1)–(2), (5), (8) | `mentor_change_allowed_transition` |
| R6 | The new mentor is chosen from the list and confirmed only with written consent | 48(3), 46(2) | CONFIRMED guard |
| R7 | A student-requested change after an accepted proposal is recorded with its consequence | 48(6)–(7) | `keeps_accepted_proposal` (enforced by the topic module later) |
| R8 | A place may be released during a long hold or an interruption | 77(5)–(6), 79(2) | `RELEASED`, `mentor_places_taken()` |
| R9 | The history of appointments is kept, never rewritten | – | `student_mentor_frozen` |

## 6. Dependencies and interactions

| With | Interaction |
|---|---|
| **RC.15** (V35, V75) | ON_HOLD, INTERRUPTED and ENDED drive R8; V75's `mentor_places_taken()` is replaced once more |
| **RC.20** (V64, V65) | Whose place does the new mentor take, and in which конкурс (Q2) |
| **RC.7 / V54** | A yearly report is filed by the mentor current on the date it covers (Q6) |
| **Slice 8** (V77, V80) | A commission approved before the change, and material shared with the old mentor (Q7, Q8) |
| **RC.13b** (V63, V67, V69) | An approved молба is signed by the current mentor |
| **RC.17** | 48(6) can void an accepted proposal, which would revoke its 27 ECTS (RC.17 Q7) |
| **Topic module** (Art. 50–55, not built) | Enforces R7 when it exists |

## 7. Out of scope

- The mentor list itself and accreditation (Art. 45–46, RC.12, RC.18): already built.
- A mentor's absence measured by the system (48(8)): it is a reason in the request.
- Notifications: Vanesa's outbox (V55–V56) can announce a confirmed change later.

## 8. Open questions for the team and the professor

| # | Question | Proposed assumption |
|---|---|---|
| Q1 | **When does a change take effect?** On the совет's decision, or on a date the decision names? | The decision's date, entered with it (`appointed_on`). |
| Q2 | **Whose place does the new mentor take?** Art. 46(2) refreshes the list *„во рамките на роковите за пријавување“*. Does a change need a free place in the current конкурс, and does the old mentor's place come back? | The new mentor needs a free place in the конкурс through which the student enrolled; the old mentor's place comes back there (as V75 does for 86(2)). |
| Q3 | **External comentors without an account** (47(2)–(3)): kept as a name and institution only? | Yes. They see nothing in the system; our own comentors log in as mentors. |
| Q4 | **How many comentors per student?** The Правилник says *„коментор“*, singular. | At most one current comentor. |
| Q5 | **What may a comentor do in the system?** 47(4): assists, following the mentor. | Read-only: the student's file, reports and Art. 42 work. No signatures, no consents. |
| Q6 | **Reports across a change** (V54, V74): who files the year in which the mentor changed? | The mentor current on the last day of the period the report covers. Earlier reports stay with their author. |
| Q7 | **Material shared before the change** (V80): does the new mentor see it? | No, as V80 already decided ("a replacement mentor does not inherit old files"). |
| Q8 | **An approved commission with the old mentor** (V77) for an Art. 42 event still to be held | It stays as approved. The new mentor sits on commissions formed after the change. |
| Q9 | **48(6) when the mentor requested the change.** The loss applies to a request *„поднесено од студентот“*. Does a joint request (BOTH) count? | Only STUDENT. BOTH and MENTOR keep the proposal. |
| Q10 | **The comentor cap across roles.** Does a professor who is mentor of 6 and comentor of 3 have a combined limit? | No. The comentor cap is separate from the mentor's places. |
| Q11 | **Releasing a place (77(5)) without the student's consent**: is the student told, and must they agree? | The совет decides on the mentor's request; the student is notified, not asked. |

## 9. Proposed slices, after approval

Claim each migration number in the group chat when the slice starts.

| Slice | Content | Size | Needs |
|---|---|---|---|
| RC.16a | `student_mentor` + back-fill + `current_mentor_id()`; rewire every reader in §2 (one migration replacing the functions and the view, Java in the same PR); tests that the old behaviour is unchanged for every enrolled student | M | Q1 |
| RC.16b | `mentor_change_request` + transitions + audit; student, mentor and совет screens; CONFIRMED swaps the appointment | M | RC.16a, Q2, Q6–Q9 |
| RC.16c | Comentor appointment, the cap of 3, external comentors; совет screen | S | RC.16a, Q3–Q5, Q10 |
| RC.16d | `RELEASED` under 77(5)/79(2), `mentor_places_taken()` once more, the return | S | RC.16a, Q11 |

RC.16a changes no behaviour on its own: after the back-fill every student's current mentor is
their proposed mentor. That makes it safe to land first and review on its own, and it is the
precondition for every other slice.
