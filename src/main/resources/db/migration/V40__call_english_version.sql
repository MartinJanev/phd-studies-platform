-- V40__call_english_version.sql
--
-- TX.19. Art. 20(1): „Конкурсот треба да биде објавен и на англиски јазик“.
--
-- WHAT WAS MISSING. call had name_en (V1) and nothing else in English. The organizer, the
-- критериуми за селекција, the другите елементи (V15) and each programme's другите давачки,
-- услови за запишување and дополнителни услови (V15) existed in one language, and
-- /open-calls showed them as entered whatever language the page was in.
--
-- WHAT THIS ADDS. An _en column beside each of those six texts, and one rule:
--
--   A конкурс is published only with an English version of every text it has in
--   Macedonian. A text left empty in Macedonian needs no translation.
--
-- WHERE THE RULE IS CHECKED, and why there:
--
--   * On the step DRAFT -> PUBLISHED, across the конкурс and all its programmes — the moment
--     Art. 20(1) speaks of. Same placement as V15's mentor-list rule and for the same reason:
--     UPDATE only, because call_study_program rows cannot exist before the call row, so an
--     INSERT of an already-published конкурс could never satisfy a rule that reads them. The
--     hand-run fixtures and the service tests that INSERT a published конкурс directly are
--     therefore not touched; every конкурс this application publishes passes through here.
--   * On any later change to one of the texts of a конкурс past DRAFT, for that row only — so
--     an administrator's correction (TX.6, AdminService.correctCall) cannot remove the
--     English version from a published конкурс, nor change the Macedonian text of one that
--     has none without supplying it.
--
-- A конкурс published before this migration may have no English version. It is not
-- migrated: there is no translation to backfill, and an invented placeholder (V15 wrote one
-- for the критериуми) would be published as if it were one. /open-calls falls back to the
-- Macedonian text for it; its first correction must supply the English.
--
-- NOT COVERED: a programme's texts changed in plain SQL after publication. The application
-- edits them only while DRAFT (CallService.updateProgrammeText / updateProgrammeTextEn).

ALTER TABLE call
    ADD COLUMN organizer_unit_en     VARCHAR(255),
    ADD COLUMN selection_criteria_en TEXT,
    ADD COLUMN other_elements_en     TEXT;

COMMENT ON COLUMN call.organizer_unit_en IS 'Art. 20(1): organizer_unit in English.';
COMMENT ON COLUMN call.selection_criteria_en IS 'Art. 20(1): selection_criteria in English.';
COMMENT ON COLUMN call.other_elements_en IS 'Art. 20(1): other_elements in English.';

ALTER TABLE call_study_program
    ADD COLUMN other_fees_en            TEXT,
    ADD COLUMN admission_conditions_en  TEXT,
    ADD COLUMN additional_conditions_en TEXT;

COMMENT ON COLUMN call_study_program.other_fees_en IS 'Art. 20(1): other_fees in English.';
COMMENT ON COLUMN call_study_program.admission_conditions_en IS 'Art. 20(1): admission_conditions in English.';
COMMENT ON COLUMN call_study_program.additional_conditions_en IS 'Art. 20(1): additional_conditions in English.';


-- A text "is there" when it has something besides whitespace.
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
    IF has_text(NEW.organizer_unit) AND NOT has_text(NEW.organizer_unit_en) THEN
        v_missing := array_append(v_missing, 'organizer_unit'::text);
    END IF;
    IF has_text(NEW.selection_criteria) AND NOT has_text(NEW.selection_criteria_en) THEN
        v_missing := array_append(v_missing, 'selection_criteria'::text);
    END IF;
    IF has_text(NEW.other_elements) AND NOT has_text(NEW.other_elements_en) THEN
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
            IF has_text(v_programme.other_fees) AND NOT has_text(v_programme.other_fees_en) THEN
                v_missing := array_append(v_missing, (v_programme.code || '.other_fees')::text);
            END IF;
            IF has_text(v_programme.admission_conditions) AND NOT has_text(v_programme.admission_conditions_en) THEN
                v_missing := array_append(v_missing, (v_programme.code || '.admission_conditions')::text);
            END IF;
            IF has_text(v_programme.additional_conditions) AND NOT has_text(v_programme.additional_conditions_en) THEN
                v_missing := array_append(v_missing, (v_programme.code || '.additional_conditions')::text);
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

-- Only on the step into PUBLISHED does it read the programmes; otherwise only this row.
-- Named so it sorts before call_lifecycle_tg, but it acts only on DRAFT -> PUBLISHED, which
-- is a legal step, so an illegal step is still reported as illegal by V15/V39.
CREATE TRIGGER call_english_version_tg
    BEFORE UPDATE ON call
    FOR EACH ROW EXECUTE FUNCTION enforce_call_english_version();
