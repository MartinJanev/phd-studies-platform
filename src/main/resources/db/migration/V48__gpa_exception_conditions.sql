-- V48__gpa_exception_conditions.sql
--
-- RC.8. The 7.50 exception has conditions of its own, and the совет decides them.
--
-- Art. 21: a просек below 8 but at least 7.5 is accepted „само по исклучок, доколку се
-- исполнети дополнителните услови утврдени од советот на студиската програма“. Until now:
--   * a programme granted the exception by setting gpa_min_exception alone — nobody stated
--     what the "дополнителни услови" are (V4 checks only that the floor exists);
--   * EligibilityEvaluator returned MET_WITH_EXCEPTION as soon as the GPA cleared the floor,
--     so the exception was granted automatically, with no one judging those conditions.
-- U5 (additional_conditions, V15) is not this: it is Art. 23(2)'s general condition for every
-- candidate, not the exception's.
--
-- 1. THE CONDITIONS ARE STATED. A programme with a gpa_min_exception carries its
--    gpa_exception_conditions (csp_gpa_exception_conditions_ck).
--
--    NOT VALID: rows created before this migration are not judged retroactively — the
--    conditions were never asked for, and inventing them would put words in the совет's
--    mouth. Every new or edited row is checked.
--
-- 2. THE COUNCIL DECIDES THEM. Nothing new in the schema: MET_WITH_EXCEPTION on U2 is now
--    written only from an explicit decision of the совет (the academic-review form's
--    gpaException, like U4), PENDING until it is made and NOT_MET when it is refused. V4
--    already lets U2 be PENDING and refuses MET_WITH_EXCEPTION where no exception is granted.

ALTER TABLE call_study_program
    ADD COLUMN gpa_exception_conditions TEXT,
    ADD CONSTRAINT csp_gpa_exception_conditions_ck CHECK (
        gpa_min_exception IS NULL
        OR length(btrim(coalesce(gpa_exception_conditions, ''))) > 0) NOT VALID;

COMMENT ON COLUMN call_study_program.gpa_exception_conditions IS
    'Art. 21: the additional conditions the совет sets for the 7.50 GPA exception';
