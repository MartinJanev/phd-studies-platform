# Правилник audit: the implementation against `regulations.pdf`

**Date:** 2026-11-29. **Source:** `docs/sources/regulations.pdf`, Правилник бр. 530/2020, read in full (Art. 1–95 and Прилог 1).
**Code checked:** migrations V1–V27, the eligibility and subject rules, every `service/impl`, `SecurityConfig`, and the templates that show a шифра.

Each finding gives the article, what the code does, where, and the fix. The tasks are in `docs/TASKS.md` under **"Regulatory compliance (RC)"**.

**Priority:**
- **P0:** the system currently does something the Правилник forbids, or produces a legally defective record. Fix first.
- **P1:** a rule the Правилник states is missing or wrong. Fix soon.
- **P2:** a whole area the Правилник regulates is not modelled. Plan it.

**⚖️** marks a finding where the professor's specification and the Правилник disagree. The Правилник is the legal act, so the fix follows it, but tell the professor before merging.

---

## P0: fix first

### RC.1 ⚖️ The координатор exercises the Совет's legal powers
> **Fixed 2026-12-08.** `V39__council_powers_to_council.sql` deletes every `COORDINATOR` edge that duplicates an `SP_COUNCIL` one (T5–T9, T13, T14; T18 stays). `SecurityConfig` gives `decide` and `/council/programmes/**` to `SP_COUNCIL` alone; the координатор keeps the queue and "save". Outcome recorded under #4 in `open-regulatory-questions.md`.

- **Правилник:**
  - Art. 23(1): the Совет decides whether prior studies are appropriate.
  - Art. 27(2): the Совет forms both прелиминарни листи.
  - Art. 28(2): the приговор goes to the Совет, and per Art. 28(3) its decision is конечна.
  - Art. 11 lists these as the Совет's competences.
  - The Правилник **has no координатор**. The раководител (Art. 13–14) only convenes the Совет and *signs its acts*; they don't decide in its place.
- **Code:**
  - `V12__coordinator_academic_review.sql` copies **every** `SP_COUNCIL` edge to `COORDINATOR`, including ranking, the preliminary outcomes and the appeal decision (T7–T9, T13, T14).
  - `SecurityConfig.java:45` lets `COORDINATOR` into `/council/**`, where the ranking and list-building screens are.
- **Effect:** a list or an eligibility decision made by one person is not an act of the Совет. Under Art. 19(2) the council decides as a collective body.
- **Fix:**
  - New migration: delete the `COORDINATOR` rows for T7, T8, T9, T13, T14 (and T5/T6 if the professor agrees).
  - Restrict `/council/{id}/lists` and the decide action to `SP_COUNCIL`.
  - The coordinator may still *prepare* an assessment (`saveAssessment`) but not *conclude* it.
  - V12's header already predicted this narrowing.

### RC.2 The dean's signature on the договор is affixed by the служба
> **Fixed 2026-12-08** (`V42__dean_actor.sql`). A `DEAN` actor role (demo account `dekan`). `SignatoryRole.forActor` maps only `DEAN` to the dean's signature, and `study_contract_signature_dean_tg` refuses a DEAN row signed by any other account, the administrator included.

- **Правилник:** Art. 32(2) says the договор is signed by the раководител, **the декан/директор** and the student.
- **Code:** `SignatoryRole.forActor` maps `ADMIN_OFFICE` and `SYSTEM_ADMIN` → `DEAN` (`model/enumerations/SignatoryRole.java`). The records then show a dean's signature that the dean never gave, and enrollment (V6 guard 2) accepts it as one.
- **Fix:** pick one of these:
  - add a `DEAN` actor role, with one dean account per unit; or
  - keep the служба as the one who *records* the signature, but require an uploaded scan of the signed договор and store `recorded_by` separately from the signatory.

  Either way, stop presenting the служба's click as the dean's signature.

### RC.3 The шифра is visible next to the name to roles that must not know it
> **Fixed 2026-12-08.** `templates/fragments.html` `appCode`: CANDIDATE, SP_COUNCIL and SYSTEM_ADMIN see the code; other roles see the name or `#id`. Also covered `review/queue`, `mentor/subjects` and the council screens the координатор can open, which this finding missed. `board/detail` shows codes with no name, as the published lists do, and is unchanged.

- **Правилник:** Art. 26(3) says the шифра is *„позната само на кандидатот и на советот на студиската програма“*. Art. 29(2) publishes the конечна листа under the same шифра.
- **Code:** these templates show `applicationCode` beside the candidate's name:
  - `review/detail.html` (`ADMIN_OFFICE`)
  - `mentor/candidates.html` (`MENTOR`)
  - `enrollment/list.html`, `enrollment/detail.html` (`ADMIN_OFFICE`, `COORDINATOR`)
  - `admin/applications.html`

  Anyone with those screens can de-anonymise the published lists.
- **Fix:** show the шифра only to `CANDIDATE` (their own) and `SP_COUNCIL`, and to `SYSTEM_ADMIN` if the professor accepts that. Other roles identify an application by name and internal id. Add a `@WebMvcTest` per screen asserting the code is absent.

### RC.4 The per-teacher subject limit counts generic courses, which Art. 38(3) excludes
> **Fixed 2026-12-08** (`V41__subject_rules_per_regulation.sql`, `SelectionRules`). Rule 2 counts KNI and INF only. Rule 1 keeps counting the generic elective: the elaborate says „изборните предмети“ there, not „стручни“. That reading is open question #17.

- **Правилник:** Art. 38(3): *„Еден студент … кај еден наставник, може да посетува и да полага најмногу два предмета, при што наставата за предметите за стекнување генерички знаења **не се земаат предвид**.“* Art. 34(1) says both the mandatory courses (Етика, Методологија) and the generic elective are "генерички знаења" courses.
- **Code:** `SelectionRules.ChosenCourse.isElective()` (`subjects/SelectionRules.java:46`) treats `GENERIC` as counted, and so does V25 (`sce_selection_upper_bounds`, `catalogue IN ('KNI','INF','GENERIC')`). A teacher who teaches a generic course and two advanced ones is wrongly blocked.
- **Fix:** count only `KNI` and `INF` for rule 2, in Java and in a new migration replacing the V25 function. Check rule 1 (≥ 3 distinct teachers) against the elaborate's wording *„изборните стручни предмети“*; it most likely should exclude `GENERIC` too. Add tests.

### RC.5 The structure of academic training (Art. 34) and the 30-ECTS semester cap (Art. 74(1)) are not enforced
> **Fixed 2026-12-08** (`V41`). `study_program.semester_ects_max`, `generic_electives` and `advanced_electives` hold the numbers (defaults 30, 1, 5). The upper bounds are refused on the pick, in Java and in `sce_selection_upper_bounds()`. The full structure is checked on signing (`sce_structure_on_sign_trg`). The mandatory courses are the catalogue's `course.mandatory` rows.

- **Правилник:**
  - Art. 34(1): academic training is exactly **Етика (3) + Методологија (3) + one generic elective from the university list (6) + five advanced courses (6 each)** = 42 ECTS (Art. 33(2)).
  - Art. 74(1): *„Студентите во еден семестар запишуваат до 30 ЕКТС-кредити.“*
- **Code:** `SubjectEnrolmentServiceImpl.addCourse` (`:98`) and `sign` check only the elaborate's teacher rules. A mentor can sign a selection with no Етика, two generic courses, or 48 ECTS in one semester. `SEMESTER_ECTS_TARGET` is only displayed.
- **Fix:**
  - The cap is an **upper bound**: refuse an add that takes a semester above 30 ECTS (Java plus a trigger).
  - The composition is a **lower bound**: check at signing that both mandatory courses, exactly one generic elective and five advanced courses are present.
  - Put the numbers in configuration or the catalogue, not literals.

### RC.6 A прелиминарна листа can be formed before the конкурс has closed
> **Fixed 2026-12-08.** `V40__preliminary_list_after_call_closed.sql` replaces V21's function: a preliminary list needs the конкурс CLOSED (or ARCHIVED), and a closed конкурс accepts no submission (V27). The line is the status rather than `submission_deadline`; closing before the рок is open question #16. The demo now closes the конкурс before step 05.

- **Правилник:** Art. 26(1): the прелиминарна листа is published *„по завршувањето на Конкурсот“*.
- **Code:** `AdmissionListServiceImpl.buildPreliminaryLists` (`:106`) and V21 check only that nobody is still under review. Neither checks `call.submission_deadline`. The submission window (V1) stays open, so an application submitted after the list is formed, but before the deadline, appears on **no** list. That is the same "vanishing candidate" defect V19/V21 were written to prevent.
- **Fix:** in a new migration and in the service, refuse to create a `PRELIMINARY_*` list while `now() <= call.submission_deadline` (or while the call is not yet `CLOSED`).

---

## P1: fix soon

### RC.7 ⚖️ The annual report has the wrong author and the wrong recipient
> **Half done as TX.21 (V54):** the mentor's own report to the `SP_COUNCIL` now exists beside V26. V26's author and approver are still to be confirmed with the professor. See `TASKS.md`.
>
> **Built 2026-12-13, to be confirmed (V74):** the fix below. The student's report stays as a separate document that the mentor approves, its final step goes to `SP_COUNCIL`, and V26's hardcoded trigger is replaced by transition rows. Open question #14 holds what the professor still has to answer.

- **Правилник:** Art. 47(1): the **ментор** *„поднесува, најмалку еднаш во годината, писмен извештај до соодветниот **совет на студиската програма**, во кој се вреднува успешноста на студентот“*.
- **Code:** V26 and `AnnualReportServiceImpl` have the **student** write the report, the mentor review it, and the **COORDINATOR** approve it. The Совет never sees it.
- **Fix (confirm with the professor):** keep the student's draft as input if wanted (Art. 40 and 44(2) have the student prepare reports that the mentor signs), but:
  - the mentor must author or sign the evaluation;
  - the final step goes to `SP_COUNCIL`, not `COORDINATOR`.

  V26's hardcoded trigger needs replacing anyway (TASKS rule), so do it then.

### RC.8 The 7.50 GPA exception is granted without its own conditions
> **Fixed 2026-12-08.** `V48__gpa_exception_conditions.sql` adds `call_study_program.gpa_exception_conditions` and `csp_gpa_exception_conditions_ck` (NOT VALID, so existing rows are not judged retroactively). `EligibilityEvaluator.evaluateU2` grants MET_WITH_EXCEPTION only on the совет's explicit decision (`EligibilityInputs.gpaException`, defaulting to PENDING). The decision is stored as the U2 outcome, read back like U4's.

- **Правилник:** Art. 21: below 8 but at least 7.5 is allowed *„само по исклучок, доколку се исполнети дополнителните услови утврдени од советот на студиската програма“*.
- **Code:**
  - `EligibilityEvaluator.evaluateU2` (`:75`) returns `MET_WITH_EXCEPTION` as soon as the GPA clears `gpa_min_exception`.
  - V4 only checks that the programme has a floor.
  - Nobody states or checks the **exception's** conditions. U5 is the general Art. 23(2) condition, not this one.
- **Fix:**
  - Add `call_study_program.gpa_exception_conditions` (text), and refuse a non-NULL `gpa_min_exception` without it.
  - Make `MET_WITH_EXCEPTION` require an explicit council decision that those conditions are met. That is a human input like U4.

### RC.9 There is no deadline for *deciding* appeals
> **Fixed 2026-12-08.** `V46__appeal_decision_deadline.sql` adds `call.appeal_decision_deadline` and `call_appeal_decision_deadline_ck`. It is enforced softly: the совет's inbox marks overdue appeals (`Call.isAppealDecisionOverdue`), because refusing a late decision would strand the candidate's appeal. Older конкурси may leave it NULL.
> **Also done independently as TX.20** on `cross-cutting-tasks`; merged so that V46 is kept and `V53__appeal_decision_deadline_frozen.sql` adds what TX.20 had beyond it: the рок is frozen after DRAFT with the other five (V33), and the inbox reads `Call.effectiveAppealDecisionDeadline()`, which falls back to the конечна листа when no рок is stated.

- **Правилник:** Art. 30 puts on the конкурс the рокови *„за пријавување …, за објавување на листите, **за одлучување по приговори** …“*.
- **Code:** `call` has `appeal_deadline`, which V16 treats as the *filing* deadline. There is no decision deadline. V16's header claims "no sixth column is missing", but Art. 30 names one.
- **Fix:**
  - Add `call.appeal_decision_deadline`, extending the order check to `appeal_deadline < appeal_decision_deadline <= final_list_date`.
  - Show overdue appeals in the council inbox.
  - Enforce it softly (a warning) or hard; decide which with the professor.

### RC.10 A mentor's consent can be changed after it has had legal effect
> **Fixed 2026-12-08.** `V43__mentor_consent_frozen.sql` (`mentor_consent_frozen_tg`) freezes INITIAL from `PRELIMINARY_ACCEPTED` and FINAL from `ENROLLED`, and `MentorServiceImpl.recordConsent` refuses first. `document_ref` stays optional; open question #18.

- **Правилник:** Art. 31: the mentor *потпишува* initial consent when the candidate applies and final consent after admission.
- **Code:**
  - `MentorServiceImpl.recordConsent` (`:142`) overwrites the consent row at any time, including **granted → refused** after the candidate is `PRELIMINARY_ACCEPTED`, `FINAL_ACCEPTED` or `ENROLLED`.
  - V3 checks consent only at the transition, so the status stays while the consent is gone. This is the same pattern as TX.10.
  - `document_ref` (the signed consent) is never required.
- **Fix:**
  - Freeze INITIAL once the application is `PRELIMINARY_ACCEPTED` or later, and FINAL once it is `ENROLLED` (a trigger).
  - Decide whether a signed document is required. Art. 31 says *потпишува*.

### RC.11 The student types their own матичен број
> **Fixed 2026-12-08.** `V45__matriculation_number_assigned.sql` (`doctoral_student_matriculation_tg`) assigns `<programme code>-<year>-<NNNN>` from one sequence. `EnrollmentService.enroll` no longer takes a number, and the screen asks for none. The format is a placeholder until FINKI's own is known; changing it is one function.

- **Правилник:** Art. 89(1): the матична книга and the досиеја are kept by the unit's служба. Art. 9(2) says the same for personal files.
- **Code:** `EnrollmentServiceImpl.enroll(applicationId, candidateUsername, matriculationNumber)` (`:168`), called from the candidate's screen (`EnrollmentController:132`). The candidate chooses the number.
- **Fix:** the служба (`ADMIN_OFFICE`) assigns the матичен број, either generated or entered by the служба. The student only confirms enrollment.

### RC.12 The mentor list can be changed outside the window Art. 46 allows, and is never confirmed by the Стручен совет
> **Fixed 2026-12-08.** `V47__mentor_list_window_and_confirmation.sql`: `call_study_program_mentor_window_tg` (no additions after the рок), `call_study_program_mentor_withdrawal_tg` (not while a pending application proposes the mentor), and `call_study_program.mentor_list_confirmed_*`, required for publication (`call_mentor_list_confirmed_tg`) and cleared when a DRAFT's list changes. The board confirms on `/board/programmes/{id}`. Supplements after publication do not need reconfirmation; open question #19.

- **Правилник:**
  - Art. 46(1): the Совет sets the list **before** the конкурс is published.
  - Art. 46(2): it is supplemented with new mentors and freed places *„во рамките на роковите за пријавување“*.
  - Art. 8: the Стручен совет *„ја потврдува листата на слободни ментори“*.
- **Code:**
  - `MentorServiceImpl.accredit` and `withdrawAccreditation` (`:72`, `:104`) work at any time, including after the submission deadline.
  - `withdrawAccreditation` succeeds even when a *submitted* (not yet accepted) application proposed that mentor, so the candidate's mentor silently becomes unaccredited.
  - There is no board confirmation.
- **Fix:**
  - Allow additions and increases until `submission_deadline` only.
  - Refuse a withdrawal while any submitted application proposes that mentor.
  - Add a "confirmed by `DOCTORAL_BOARD`" mark required before publication. Confirm with the professor whether to enforce it or only record it.

### RC.13 Chosen subjects can be changed freely after enrollment
> **Fixed in V44, V63 and V67.** V44 freezes signed choices after enrollment. V63 records the молба and the совет's decision. V67 records the mentor's completion when the exact approved subjects have been withdrawn and added in one transaction.

- **Правилник:** Art. 37(3)–(4): a change of chosen subjects needs a **request** (molba) and a fee, and the **Совет decides**.
- **Code:** `SubjectEnrolmentServiceImpl.withdrawSignature` (`:187`) plus `removeCourse` let the mentor unsign and swap subjects at any time, including after `ENROLLED`. There is no request and no council decision.
- **Fix:** after `ENROLLED`, withdrawing a signature is possible only through a recorded change request approved by `SP_COUNCIL`. The fee is outside the system; record it as a field if wanted.

### RC.14 One full mentor blocks the whole прелиминарна листа
> **Encoded, pending the professor (#22).** `buildPreliminaryLists` rejects the candidate with `NO_MENTOR_CAPACITY` and moves the line. V65 serializes the list build and capacity decisions across programmes of the same конкурс.

- **Правилник:** Art. 20(3): enrolment follows *„бројот на слободни места на акредитираните ментори“*. The `NO_MENTOR_CAPACITY` reason already exists (V2).
- **Code:** `AdmissionListServiceImpl.buildPreliminaryLists` (`:132`) admits strictly by rank. If a high-ranked candidate's mentor is full, V3 refuses the transition and **the whole build rolls back**. The Совет cannot form the lists at all until someone changes the ranking by hand.
- **Fix (confirm the reading):** when V3 refuses on mentor capacity, place that candidate on the rejected list with `NO_MENTOR_CAPACITY` and move the line to the next one. Alternatively, show the conflict before the build so the Совет can decide.

---

## P2: areas the Правилник regulates that are not modelled

### RC.15 The doctoral student's status lifecycle
> **Built (V35, V75), with open assumptions (question #15).** The four statuses, мирување, extensions and the рок are V35's. V75 frees the mentor's place when a status ends (86(2)) and the staff screens point at files that need a check (76(2)–(3), 78(3)–(4), 79(1)). Art. 77(5)–(6) and 79(2) go with RC.16.

- **Art. 76:** 6 years from enrolment to finish everything and defend. After that the status is lost. The Совет may extend by up to 2 years, on request, before the deadline.
- **Art. 77–78 мирување:** on request with documents, by Совет decision. The Art. 76 clock **stops**. The student must reactivate within 15 days. After 2 semesters the mentor may take a new student.
- **Art. 79 прекин:** no semester enrolled, or no obligation fulfilled, for more than 3 semesters.
- **Art. 86 престанок:** status ends, and the mentor's place is freed (86(2)).
- **Code:** `doctoral_student` has `academic_status` restricted to `ENROLLED_DOCTORAL` and only `enrolled_at`. None of the above exists.
- **Overlaps:** A42.0d (current semester), TX.8 and open question #5. Design them together. This is the "who advances the semester, and what about pauses" question A42.0d already asks.

### RC.16 Mentor appointment, change and comentor
> **Design proposed, awaiting approval:** [`rc16-mentor-design.md`](rc16-mentor-design.md). Nothing is built; its first slice (RC.16a) back-fills today's mentors and changes no behaviour.

- **Art. 11:** the Совет **назначува** the mentor/comentor and decides on a change.
- **Art. 47(2)–(5):** comentor on a joint proposal of student and mentor, approved by the Совет; a comentor from abroad must meet the mentor conditions; **at most 3 students per comentor**.
- **Art. 48:** change of mentor on request (student, mentor or both), Совет decision, written consent of the new mentor; consequences for an accepted project (48(6)–(7)); a change by the Совет's own decision after more than 6 months' absence (48(8)).
- **Code:** the mentor *is* `application.proposed_mentor_id` forever (`doctoral_student_full` reads it from there). There is no appointment act, no comentor, no change procedure or history.

### RC.17 Earned credits and grades are not recorded
> **Partly built (V82, RC.17b):** course attempts and grades, recorded by the служба, one pass per course, re-enrolment under 74(2). Design: [`rc17-credits-design.md`](rc17-credits-design.md); readings as encoded: `open-regulatory-questions.md` #29. The other components and the Art. 50/62 gates remain.

- **Art. 50:** a doctoral topic may be submitted only after **60 ECTS**: 42 from courses, ≥ 4 from a conference, 14 from research.
- **Art. 62(1):** the thesis may be submitted only after **154 ECTS** and two published papers.
- **Art. 74(2):** subjects not completed are re-enrolled in the next semester.
- **Code:** `student_course_enrolment` records *chosen* subjects only: no grade, no "passed", no re-enrolment. A42.6a will add activity ECTS, but courses, research (Art. 40), mobility (Art. 41) and publications (Art. 43) have nowhere to live. Every later gate depends on this.

### RC.18 Who may be a mentor, and who may be раководител
> **Art. 45 fixed 2026-12-11.** `V57__mentor_eligibility.sql` records the звање (`professor.academic_rank`, `retired`) and the Одбор's решение (`mentor.accreditation_decision_*`), seeds Табела 8.1, and `call_study_program_mentor_eligibility_tg` keeps a доцент or a retired вонреден професор off a конкурс's list. Art. 13(3) is still open (#4).

- **Art. 45:** a mentor is a редовен or вонреден професор (or one with suspended employment, or a retired редовен професор), **accredited by the Одбор за акредитација**.
- **Art. 13(3):** the раководител must be one of the programme's accredited mentors.
- **Code:** `mentor` has only `active`. `professor.title` is free text. Nothing checks either rule. Record the title and accreditation as data and check them when accrediting a mentor for a конкурс.

### RC.19 The конкурс in English
> **Fixed 2026-12-08.** `V50__call_english_version.sql` adds `_en` columns for the organizer, criteria, other elements and each programme's four texts. `call_zenglish_version_tg` and `CallServiceImpl.advance` refuse publication while a text stated in Macedonian has no English. The public конкурс shows the English under `?lang=en` (`fragments :: localized`), and Macedonian where an older конкурс has none.
> **Also done independently as TX.19** on `cross-cutting-tasks`; merged so that V50 is kept and `V52__call_english_version_complete.sql` adds what TX.19 had beyond it: the English назив is required too, the rule still holds when a published конкурс is corrected, and the refusal names the missing texts (`CallService.missingEnglish` lists the same).

- **Art. 20(1):** on the University's and the units' websites the конкурс *„треба да биде објавен и на англиски јазик“*.
- **Code:** only `call.name_en` exists. Selection criteria, conditions, fees and other elements are Macedonian only, and `/open-calls` has no English version of them.

### RC.20 Mentor capacity across programmes
> **Encoded in V64 and V65, pending the professor (#22).** `mentor_places_taken` counts occupancy across every programme of the конкурс. V65 enforces one quota for the mentor and preserves places already occupied as candidates move through final acceptance and enrollment.

- A mentor accredited on both programmes of one конкурс gets two independent slot counters (V3 counts per `call_study_program`). Art. 20(3) speaks of the mentor's free places, not a per-programme quota.
- Decide whether a mentor's places are per person per конкурс. If so, count across all of that конкурс's programmes.

### RC.21 The administrator override can reopen decisions the Правилник makes final
> **Fixed 2026-12-08.** `V49__final_override_needs_a_reason.sql` (`application_final_override_reason_tg`): SYSTEM_ADMIN leaving FINAL_ACCEPTED, FINAL_REJECTED or ENROLLED needs a written reason in `app.transition_note`, which V2 stores in the audit row. `AdminServiceImpl.forceStatus` refuses first, and the admin screen has a reason field. The reason is required, not judged.

- Art. 28(3) makes the appeal decision final, and Art. 29(3) makes the конечна листа final. V10 lets `SYSTEM_ADMIN` move any application from `FINAL_REJECTED` to `FINAL_ACCEPTED`. It is audited, but it needs no reason.
- **Fix:** require a reason and note on SYSTEM_ADMIN transitions out of a status the Правилник calls final. Better, refuse them unless `app.admin_override` is set explicitly, as V7 does for published lists.

---

## Checked and correct (no action)

| Rule | Where |
|---|---|
| Art. 20(4): published at least 5 months before teaching | V1 `call_published_5_months_ck` |
| Art. 20(5): required elements of the конкурс | V1, V15 |
| Art. 21: ECTS збирно, GPA посебно (worst cycle) | V1, `EligibilityEvaluator` |
| Art. 21: English B2 by certificate or by an English-taught diploma | U3 |
| Art. 25: all required documents at submission | V5 |
| Art. 26(3) / 29(2): published lists show the шифра only | V7 `published_admission_list` |
| Art. 28(3): appeal decision is final | V8 |
| Art. 29(3): the published final list is immutable | V7 |
| Art. 30: submission, appeal-filing and enrollment deadlines | V1, V16, V17 |
| Art. 31: initial and final consent gate acceptance and enrollment | V3 |
| Art. 32: three signatures before ENROLLED | V6 (but see RC.2 on *who* signs) |
| Art. 20(3): mentor and programme capacity under concurrency | V3 (`FOR UPDATE`) |

**Out of scope for FINKI, not checked further:** Art. 22 (other faculties' variants), Art. 35 (group teaching ≥ 5 students), Art. 38(1)–(2) (teacher engagement plan; at most 3 courses per teacher), Art. 39 (visiting teachers), Art. 49–73 (topic, thesis, defence, diploma; future modules), Art. 80–87 (transfers, guest students), Art. 88 (tuition payments).
