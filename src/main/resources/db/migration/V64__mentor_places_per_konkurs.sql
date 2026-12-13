-- V64__mentor_places_per_konkurs.sql
--
-- RC.20. A mentor's places are counted per person per конкурс, not per programme.
--
--   Art. 20(3)  „Запишувањето … се врши според бројот на слободни места на акредитираните
--               ментори“: the free places are the mentor's, not a programme's quota.
--
-- V3 counted a mentor's occupied places only within one call_study_program, so a mentor
-- accredited on both programmes of a конкурс with 3 places on each could take 6 students.
-- Now every occupying application of that mentor in the same конкурс counts, against the
-- places of the programme being filled. Reading encoded (open-regulatory-questions.md #22):
-- the mentor's number of places is the one on the row being filled; with the same number on
-- every programme, as the служба enters it, that is the mentor's number for the конкурс.
-- Reversible: drop the call join in mentor_places_taken to count per programme again.
--
-- mentor_places_taken is also what AdmissionListServiceImpl asks before it admits a
-- candidate (RC.14), so the list and the guard count the same way.

CREATE FUNCTION mentor_places_taken(p_call_study_program_id BIGINT, p_mentor_id BIGINT, p_exclude_application_id BIGINT)
RETURNS INTEGER LANGUAGE sql STABLE AS $$
    SELECT count(*)::INTEGER
      FROM application a
      JOIN call_study_program csp ON csp.id = a.call_study_program_id
     WHERE csp.call_id = (SELECT call_id FROM call_study_program WHERE id = p_call_study_program_id)
       AND a.proposed_mentor_id = p_mentor_id
       AND a.status IN ('PRELIMINARY_ACCEPTED', 'FINAL_ACCEPTED', 'ENROLLED')
       AND a.id IS DISTINCT FROM p_exclude_application_id;
$$;

COMMENT ON FUNCTION mentor_places_taken(BIGINT, BIGINT, BIGINT) IS
    'Art. 20(3), RC.20: a mentor''s occupied places across every programme of the конкурс.';

-- V3's guard with (3) counted per конкурс; everything else as V3 wrote it.
CREATE OR REPLACE FUNCTION enforce_mentor_capacity()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_mentor_slots INTEGER;
    v_mentor_used  INTEGER;
    v_csp_slots    INTEGER;
    v_csp_used     INTEGER;
BEGIN
    IF TG_OP = 'UPDATE' AND NEW.status IS NOT DISTINCT FROM OLD.status THEN
        RETURN NEW;
    END IF;

    IF NEW.status NOT IN ('PRELIMINARY_ACCEPTED', 'FINAL_ACCEPTED', 'ENROLLED') THEN
        RETURN NEW;
    END IF;

    IF NEW.proposed_mentor_id IS NULL THEN
        RAISE EXCEPTION 'acceptance requires a proposed mentor (Art. 20(3))'
            USING ERRCODE = 'check_violation';
    END IF;

    -- Lock every accreditation row of this mentor in the конкурс: acceptances onto the same
    -- mentor through different programmes are serialised too, now that they share a count.
    PERFORM 1
      FROM call_study_program_mentor cspm
      JOIN call_study_program csp ON csp.id = cspm.call_study_program_id
     WHERE cspm.mentor_id = NEW.proposed_mentor_id
       AND csp.call_id = (SELECT call_id FROM call_study_program WHERE id = NEW.call_study_program_id)
     ORDER BY cspm.call_study_program_id
       FOR UPDATE OF cspm;

    SELECT cspm.slots INTO v_mentor_slots
      FROM call_study_program_mentor cspm
     WHERE cspm.call_study_program_id = NEW.call_study_program_id
       AND cspm.mentor_id = NEW.proposed_mentor_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION
            'proposed mentor % is not accredited with free slots for this конкурс/programme (Art. 20(3))',
            NEW.proposed_mentor_id
            USING ERRCODE = 'check_violation';
    END IF;

    -- Art. 31 consent gates.
    IF NEW.status = 'PRELIMINARY_ACCEPTED' AND NOT EXISTS (
        SELECT 1 FROM mentor_consent mc
         WHERE mc.application_id = NEW.id AND mc.mentor_id = NEW.proposed_mentor_id
           AND mc.stage = 'INITIAL' AND mc.granted
    ) THEN
        RAISE EXCEPTION 'acceptance requires the mentor''s initial consent (Art. 31)'
            USING ERRCODE = 'check_violation';
    END IF;

    IF NEW.status = 'ENROLLED' AND NOT EXISTS (
        SELECT 1 FROM mentor_consent mc
         WHERE mc.application_id = NEW.id AND mc.mentor_id = NEW.proposed_mentor_id
           AND mc.stage = 'FINAL' AND mc.granted
    ) THEN
        RAISE EXCEPTION 'enrollment requires the mentor''s final consent (Art. 31)'
            USING ERRCODE = 'check_violation';
    END IF;

    -- (3) the mentor's own capacity, across the конкурс (RC.20)
    v_mentor_used := mentor_places_taken(NEW.call_study_program_id, NEW.proposed_mentor_id, NEW.id);
    IF v_mentor_used + 1 > v_mentor_slots THEN
        RAISE EXCEPTION
            'mentor % capacity exceeded: % slot(s), % already taken (Art. 20(3))',
            NEW.proposed_mentor_id, v_mentor_slots, v_mentor_used
            USING ERRCODE = 'check_violation';
    END IF;

    -- (4) the programme's total capacity (Art. 20(5))
    SELECT csp.available_slots INTO v_csp_slots
      FROM call_study_program csp
     WHERE csp.id = NEW.call_study_program_id
       FOR UPDATE;
    SELECT count(*) INTO v_csp_used
      FROM application a
     WHERE a.call_study_program_id = NEW.call_study_program_id
       AND a.status IN ('PRELIMINARY_ACCEPTED', 'FINAL_ACCEPTED', 'ENROLLED')
       AND a.id <> NEW.id;
    IF v_csp_used + 1 > v_csp_slots THEN
        RAISE EXCEPTION
            'programme capacity exceeded: % slot(s), % already taken (Art. 20(5))',
            v_csp_slots, v_csp_used
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$;
