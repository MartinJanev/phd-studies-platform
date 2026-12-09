-- V52__call_english_version_complete.sql
--
-- TX.19 on top of RC.19 (V50). Two branches encoded Art. 20(1) — „конкурсот треба да биде
-- објавен и на англиски јазик“ — independently; V50 is the one kept, and this migration adds
-- what the other (cross-cutting-tasks' former V40) required and V50 does not:
--
--   * the English НАЗИВ. name_en is NOT NULL since V1, but a blank one is no translation;
--     publication now needs it written.
--   * THE RULE HOLDS AFTER PUBLICATION. V50 checks only the step DRAFT -> PUBLISHED. A
--     published конкурс's texts can still be corrected by an administrator
--     (AdminService.correctCall), and a correction must not leave a Macedonian text without
--     its English. So the trigger now fires on every UPDATE of call, and past DRAFT re-checks
--     the конкурс's own texts whenever one of them, or its English, changes. Programme texts
--     are checked at publication, as in V50 — no screen edits them after it.
--   * The refusal NAMES what is missing — 'organizer_unit', 'INF.admission_conditions' —
--     in the same order as CallService.missingEnglish, so the screen and the database agree.
--
-- The trigger keeps V50's name, call_zenglish_version_tg, so it still fires after V15's
-- call_lifecycle_tg and V47's call_mentor_list_confirmed_tg (one event, name order).

-- Non-blank text. Also used by V54 (mentor_report).
CREATE OR REPLACE FUNCTION has_text(v TEXT)
RETURNS BOOLEAN
LANGUAGE sql
IMMUTABLE
AS $$ SELECT v IS NOT NULL AND length(btrim(v)) > 0 $$;

CREATE OR REPLACE FUNCTION enforce_call_english_version()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_publishing BOOLEAN := OLD.status = 'DRAFT' AND NEW.status = 'PUBLISHED';
    v_missing    TEXT[]  := '{}';
    v_programme  RECORD;
BEGIN
    IF NEW.status = 'DRAFT' THEN
        RETURN NEW;
    END IF;

    IF NOT v_publishing
       AND NEW.name_en               IS NOT DISTINCT FROM OLD.name_en
       AND NEW.organizer_unit        IS NOT DISTINCT FROM OLD.organizer_unit
       AND NEW.organizer_unit_en     IS NOT DISTINCT FROM OLD.organizer_unit_en
       AND NEW.selection_criteria    IS NOT DISTINCT FROM OLD.selection_criteria
       AND NEW.selection_criteria_en IS NOT DISTINCT FROM OLD.selection_criteria_en
       AND NEW.other_elements        IS NOT DISTINCT FROM OLD.other_elements
       AND NEW.other_elements_en     IS NOT DISTINCT FROM OLD.other_elements_en THEN
        RETURN NEW;    -- nothing this rule is about has changed
    END IF;

    IF NOT has_text(NEW.name_en) THEN
        v_missing := array_append(v_missing, 'name'::text);
    END IF;
    IF lacks_english(NEW.organizer_unit, NEW.organizer_unit_en) THEN
        v_missing := array_append(v_missing, 'organizer_unit'::text);
    END IF;
    IF lacks_english(NEW.selection_criteria, NEW.selection_criteria_en) THEN
        v_missing := array_append(v_missing, 'selection_criteria'::text);
    END IF;
    IF lacks_english(NEW.other_elements, NEW.other_elements_en) THEN
        v_missing := array_append(v_missing, 'other_elements'::text);
    END IF;

    IF v_publishing THEN
        FOR v_programme IN
            SELECT sp.code, csp.*
              FROM call_study_program csp
              JOIN study_program sp ON sp.id = csp.study_program_id
             WHERE csp.call_id = NEW.id
             ORDER BY sp.code
        LOOP
            IF lacks_english(v_programme.other_fees, v_programme.other_fees_en) THEN
                v_missing := array_append(v_missing, (v_programme.code || '.other_fees')::text);
            END IF;
            IF lacks_english(v_programme.admission_conditions, v_programme.admission_conditions_en) THEN
                v_missing := array_append(v_missing, (v_programme.code || '.admission_conditions')::text);
            END IF;
            IF lacks_english(v_programme.additional_conditions, v_programme.additional_conditions_en) THEN
                v_missing := array_append(v_missing, (v_programme.code || '.additional_conditions')::text);
            END IF;
            IF lacks_english(v_programme.gpa_exception_conditions, v_programme.gpa_exception_conditions_en) THEN
                v_missing := array_append(v_missing, (v_programme.code || '.gpa_exception_conditions')::text);
            END IF;
        END LOOP;
    END IF;

    IF cardinality(v_missing) > 0 THEN
        RAISE EXCEPTION
            'конкурсот се објавува и на англиски јазик (чл. 20(1)); недостасува англиска верзија за: %',
            array_to_string(v_missing, ', ')
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER call_zenglish_version_tg ON call;
CREATE TRIGGER call_zenglish_version_tg
    BEFORE UPDATE ON call
    FOR EACH ROW EXECUTE FUNCTION enforce_call_english_version();
