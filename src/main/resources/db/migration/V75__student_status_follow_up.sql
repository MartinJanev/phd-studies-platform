-- V75__student_status_follow_up.sql
--
-- RC.15, the parts V35 left open and that need no decision from anybody.
--
--   Art. 86(2)     „При престанок на статусот на студентот … на менторот му се ослободува место и
--                  може да прими нов студент“. mentor_places_taken (V64) kept counting the student,
--                  because the application stays ENROLLED for good (V34, V35).
--   Art. 78(3)-(4) the student reactivates within 15 days after the reasons for the мирување end,
--                  or the status ends. Nothing recorded when they were expected to end.
--
-- WHAT IS NOT HERE
--   * Nothing ends a status by itself. ENDED cannot be undone (Art. 76(4)), and the start of the
--     Art. 76(1) clock is still an assumption (open-regulatory-questions.md #15). The staff
--     screens point at the student; a person decides.
--   * Art. 77(5)-(6) and 79(2), the mentor taking a new student in the place of one on hold or
--     interrupted. When the first student returns they may need another mentor, and changing the
--     mentor is RC.16.
--   * The programme's own places (Art. 20(5)). Art. 86(2) frees the mentor's place only.
--
-- Places are counted per конкурс (Art. 20(3), V64), so the place comes back in the конкурс the
-- student enrolled through. A later конкурс states its own number of free places.

-- As V64, less the students whose status has ended.
CREATE OR REPLACE FUNCTION mentor_places_taken(p_call_study_program_id BIGINT, p_mentor_id BIGINT, p_exclude_application_id BIGINT)
RETURNS INTEGER LANGUAGE sql STABLE AS $$
    SELECT count(*)::INTEGER
      FROM application a
      JOIN call_study_program csp ON csp.id = a.call_study_program_id
     WHERE csp.call_id = (SELECT call_id FROM call_study_program WHERE id = p_call_study_program_id)
       AND a.proposed_mentor_id = p_mentor_id
       AND a.status IN ('PRELIMINARY_ACCEPTED', 'FINAL_ACCEPTED', 'ENROLLED')
       AND a.id IS DISTINCT FROM p_exclude_application_id
       AND NOT EXISTS (SELECT 1 FROM doctoral_student ds
                        WHERE ds.application_id = a.id AND ds.academic_status = 'ENDED');
$$;

COMMENT ON FUNCTION mentor_places_taken(BIGINT, BIGINT, BIGINT) IS
    'Art. 20(3), RC.20: a mentor''s occupied places across every programme of the конкурс. Art. 86(2), RC.15: a student whose status ended no longer takes one.';

-- Optional: Art. 77 does not require the decision to name an end. NULL = it did not.
ALTER TABLE doctoral_student_hold
    ADD COLUMN expected_end_on DATE,
    ADD CONSTRAINT doctoral_student_hold_expected_ck
        CHECK (expected_end_on IS NULL OR expected_end_on >= started_on);

COMMENT ON COLUMN doctoral_student_hold.expected_end_on IS
    'Until when the мирување was granted, if the decision says so. The 15 days of Art. 78(3) are counted from it. ended_on is when it really ended.';
