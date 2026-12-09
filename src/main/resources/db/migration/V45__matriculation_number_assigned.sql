-- V45__matriculation_number_assigned.sql
--
-- RC.11. The матичен број is assigned, not typed by the student.
--
-- Art. 89(1): the матична книга and the досиеја are kept by the unit's служба (Art. 9(2) says
-- the same of personal files). Until now the candidate chose their own number on the
-- enrollment screen — EnrollmentServiceImpl.enroll took it as a parameter — so a student
-- picked the identifier of their own record in the book the служба keeps.
--
-- THE RULE. A досие inserted without a number is given the next one:
--
--     <study programme code>-<year of enrollment>-<sequence, 4 digits>      e.g. KNI-2026-0007
--
-- One sequence for the whole book, so numbers never repeat (V6's UNIQUE stays the authority).
-- The service no longer accepts a number at all; the candidate only confirms enrollment.
--
-- THE FORMAT IS A PLACEHOLDER. FINKI's own format is not in any source we hold. Changing it is
-- one function, in a new migration; numbers already given keep theirs. A number supplied
-- explicitly (an import, a correction by the служба with psql) is still accepted.

CREATE SEQUENCE doctoral_student_matriculation_seq;

CREATE OR REPLACE FUNCTION assign_matriculation_number()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_code VARCHAR(32);
BEGIN
    IF NEW.matriculation_number IS NOT NULL THEN
        RETURN NEW;
    END IF;

    SELECT sp.code INTO v_code
      FROM application a
      JOIN call_study_program csp ON csp.id = a.call_study_program_id
      JOIN study_program sp       ON sp.id = csp.study_program_id
     WHERE a.id = NEW.application_id;

    NEW.matriculation_number := format('%s-%s-%s',
            v_code,
            to_char(COALESCE(NEW.enrolled_at, now()), 'YYYY'),
            lpad(nextval('doctoral_student_matriculation_seq')::text, 4, '0'));
    RETURN NEW;
END;
$$;

CREATE TRIGGER doctoral_student_matriculation_tg
    BEFORE INSERT ON doctoral_student
    FOR EACH ROW EXECUTE FUNCTION assign_matriculation_number();
