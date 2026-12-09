-- V50__call_english_version.sql
--
-- RC.19. The конкурс is published in English too.
--
-- Art. 20(1): on the websites of the University and its units, the конкурс „треба да биде
-- објавен и на англиски јазик“. Until now only call.name_en existed — and no screen showed even
-- that. Every Art. 20(5) text (V15) was Macedonian only.
--
-- THE COLUMNS mirror each Art. 20(5) text the конкурс states in Macedonian:
--   call                organizer_unit, selection_criteria, other_elements
--   call_study_program  admission_conditions, additional_conditions, other_fees,
--                       gpa_exception_conditions (V48)
-- Each gets an _en twin. The public конкурс (/open-calls) shows the English one under ?lang=en.
--
-- THE RULE. A конкурс is published only when every Macedonian text it states (non-blank) has a
-- non-blank English counterpart. A text left blank in Macedonian needs none. Checked on
-- DRAFT -> PUBLISHED, like V47; named with a `z` so it fires after V15's call_lifecycle_tg and
-- V47's call_mentor_list_confirmed_tg (one event fires in name order — the convention of
-- application_zenroll_*), and their refusals are reported first.
--
-- What "English" means is not checked — only that something was written. A translation is a
-- human act; the database can only refuse its absence.

ALTER TABLE call
    ADD COLUMN organizer_unit_en     VARCHAR(255),
    ADD COLUMN selection_criteria_en TEXT,
    ADD COLUMN other_elements_en     TEXT;

ALTER TABLE call_study_program
    ADD COLUMN admission_conditions_en     TEXT,
    ADD COLUMN additional_conditions_en    TEXT,
    ADD COLUMN other_fees_en               TEXT,
    ADD COLUMN gpa_exception_conditions_en TEXT;

-- Present in Macedonian, absent in English.
CREATE OR REPLACE FUNCTION lacks_english(p_mk TEXT, p_en TEXT)
RETURNS BOOLEAN
LANGUAGE sql IMMUTABLE
AS $$
    SELECT length(btrim(coalesce(p_mk, ''))) > 0 AND length(btrim(coalesce(p_en, ''))) = 0;
$$;

CREATE OR REPLACE FUNCTION enforce_call_english_version()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_missing TEXT;
BEGIN
    IF NOT (OLD.status = 'DRAFT' AND NEW.status = 'PUBLISHED') THEN
        RETURN NEW;
    END IF;

    SELECT string_agg(what, ', ') INTO v_missing FROM (
        SELECT 'organizer_unit' AS what WHERE lacks_english(NEW.organizer_unit, NEW.organizer_unit_en)
        UNION ALL SELECT 'selection_criteria' WHERE lacks_english(NEW.selection_criteria, NEW.selection_criteria_en)
        UNION ALL SELECT 'other_elements' WHERE lacks_english(NEW.other_elements, NEW.other_elements_en)
        UNION ALL
        SELECT 'programme ' || csp.id
          FROM call_study_program csp
         WHERE csp.call_id = NEW.id
           AND (lacks_english(csp.admission_conditions, csp.admission_conditions_en)
             OR lacks_english(csp.additional_conditions, csp.additional_conditions_en)
             OR lacks_english(csp.other_fees, csp.other_fees_en)
             OR lacks_english(csp.gpa_exception_conditions, csp.gpa_exception_conditions_en))
    ) missing;

    IF v_missing IS NOT NULL THEN
        RAISE EXCEPTION
            'чл. 20 ст. 1: конкурсот се објавува и на англиски јазик — недостасува: %', v_missing
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER call_zenglish_version_tg
    BEFORE UPDATE OF status ON call
    FOR EACH ROW EXECUTE FUNCTION enforce_call_english_version();
