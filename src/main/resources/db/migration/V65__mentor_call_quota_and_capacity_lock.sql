-- Art. 20(3) and (5), Art. 31: one mentor quota per конкурс, and a list build's check
-- and use of that capacity are serialized with every new reservation in the конкурс.
-- Use the smallest configured quota on upgrade so mismatches do not make new places.
-- A move between occupying statuses retains its place, including pre-existing overbooking.

WITH quotas AS (
    SELECT csp.call_id, cspm.mentor_id, min(cspm.slots) AS slots
      FROM call_study_program_mentor cspm
      JOIN call_study_program csp ON csp.id = cspm.call_study_program_id
     GROUP BY csp.call_id, cspm.mentor_id
)
UPDATE call_study_program_mentor cspm
   SET slots = quotas.slots
  FROM call_study_program csp JOIN quotas ON quotas.call_id = csp.call_id
 WHERE csp.id = cspm.call_study_program_id AND quotas.mentor_id = cspm.mentor_id
   AND cspm.slots <> quotas.slots;

-- One lock per call, acquired before the first capacity check. NO KEY UPDATE stays compatible
-- with foreign-key checks on the call. The caller must count after acquiring it.
CREATE FUNCTION lock_call_admission_capacity(p_call_study_program_id BIGINT) RETURNS BIGINT
LANGUAGE sql VOLATILE AS $$
    SELECT c.id
      FROM call c JOIN call_study_program csp ON csp.call_id = c.id
     WHERE csp.id = p_call_study_program_id
       FOR NO KEY UPDATE OF c;
$$;

-- Take the same lock for changes to capacity and accreditation; V47 still governs the window.
CREATE FUNCTION guard_mentor_quota_write() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        PERFORM lock_call_admission_capacity(OLD.call_study_program_id);
        RETURN OLD;
    END IF;

    IF TG_OP = 'UPDATE' THEN
        IF NEW.call_study_program_id <> OLD.call_study_program_id OR NEW.mentor_id <> OLD.mentor_id THEN
            RAISE EXCEPTION 'an accreditation keeps its mentor and call programme'
                USING ERRCODE = 'check_violation';
        END IF;
        IF NEW.slots = OLD.slots THEN
            RETURN NEW;
        END IF;
    END IF;

    PERFORM lock_call_admission_capacity(NEW.call_study_program_id);
    IF TG_OP = 'UPDATE' AND NEW.slots < OLD.slots
       AND NEW.slots < mentor_places_taken(NEW.call_study_program_id, NEW.mentor_id, NULL) THEN
        RAISE EXCEPTION 'mentor places cannot be reduced below the number already occupied in the конкурс'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER call_study_program_mentor_quota_write_tg
    BEFORE INSERT OR UPDATE OR DELETE ON call_study_program_mentor
    FOR EACH ROW EXECUTE FUNCTION guard_mentor_quota_write();

-- The programme rows keep the accreditation and expose the same quota. Defer the equality
-- check so a single transaction can change that quota through all of its programme rows.
CREATE FUNCTION enforce_call_mentor_quota() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF (
        SELECT min(cspm.slots) <> max(cspm.slots)
          FROM call_study_program_mentor cspm
          JOIN call_study_program csp ON csp.id = cspm.call_study_program_id
         WHERE csp.call_id = (SELECT call_id FROM call_study_program WHERE id = NEW.call_study_program_id)
           AND cspm.mentor_id = NEW.mentor_id
    ) THEN
        RAISE EXCEPTION 'mentor places must agree across programmes of the same конкурс'
            USING ERRCODE = 'check_violation', CONSTRAINT = 'call_study_program_mentor_quota_tg';
    END IF;
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER call_study_program_mentor_quota_tg
    AFTER INSERT OR UPDATE ON call_study_program_mentor
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION enforce_call_mentor_quota();

CREATE OR REPLACE FUNCTION enforce_mentor_capacity() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    v_mentor_slots INTEGER;
    v_mentor_used  INTEGER;
    v_csp_slots    INTEGER;
    v_csp_used     INTEGER;
    v_same_place   BOOLEAN := FALSE;
BEGIN
    IF NEW.status NOT IN ('PRELIMINARY_ACCEPTED', 'FINAL_ACCEPTED', 'ENROLLED') THEN
        RETURN NEW;
    END IF;

    IF TG_OP = 'UPDATE' THEN
        v_same_place := OLD.status IN ('PRELIMINARY_ACCEPTED', 'FINAL_ACCEPTED', 'ENROLLED')
             AND NEW.proposed_mentor_id IS NOT DISTINCT FROM OLD.proposed_mentor_id
             AND NEW.call_study_program_id = OLD.call_study_program_id;
        IF v_same_place AND NEW.status = OLD.status THEN
            RETURN NEW;
        END IF;
    END IF;

    IF NEW.proposed_mentor_id IS NULL THEN
        RAISE EXCEPTION 'acceptance requires a proposed mentor (Art. 20(3))'
            USING ERRCODE = 'check_violation';
    END IF;

    PERFORM lock_call_admission_capacity(NEW.call_study_program_id);

    SELECT cspm.slots INTO v_mentor_slots
      FROM call_study_program_mentor cspm
     WHERE cspm.call_study_program_id = NEW.call_study_program_id AND cspm.mentor_id = NEW.proposed_mentor_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION
            'proposed mentor % is not accredited with free slots for this конкурс/programme (Art. 20(3))',
            NEW.proposed_mentor_id
            USING ERRCODE = 'check_violation';
    END IF;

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

    IF v_same_place THEN
        RETURN NEW;
    END IF;

    v_mentor_used := mentor_places_taken(NEW.call_study_program_id, NEW.proposed_mentor_id, NEW.id);
    IF v_mentor_used + 1 > v_mentor_slots THEN
        RAISE EXCEPTION
            'mentor % capacity exceeded: % slot(s), % already taken (Art. 20(3))',
            NEW.proposed_mentor_id, v_mentor_slots, v_mentor_used
            USING ERRCODE = 'check_violation';
    END IF;

    SELECT csp.available_slots INTO v_csp_slots
      FROM call_study_program csp
     WHERE csp.id = NEW.call_study_program_id
       FOR NO KEY UPDATE;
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

DROP TRIGGER application_zcapacity_guard ON application;
CREATE TRIGGER application_zcapacity_guard
    BEFORE INSERT OR UPDATE OF status, call_study_program_id, proposed_mentor_id ON application
    FOR EACH ROW EXECUTE FUNCTION enforce_mentor_capacity();
