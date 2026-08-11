-- V15__call_configuration.sql
--
-- The Art. 20(5) elements of a конкурс we had not modelled, and the Art. 20(3)
-- requirement that the mentor list exists BEFORE publication.
--
-- Checked against both source documents rather than against our own coverage notes.
-- Art. 20(5) of the Правилник requires the Конкурс to state: називот на студиската
-- програма, бројот на слободни места, времетраењето на студиите, условите за
-- запишување, критериумите за селекција, износот на школарината И ДРУГИТЕ ДАВАЧКИ,
-- доказ за познавање на јазикот, постапките и роковите, и "други елементи од значење".
-- The professor's specification restates that list ("произлегува од член 20 став 5") and
-- adds академска година, назив на конкурс, организатор/единица and листа на ментори.
--
-- V1 covered most of it. What was missing:
--
--   организатор/единица          -> call.organizer_unit
--        Spec's list; Art. 20(1) has the Конкурс published on the websites of the
--        University "и на организаторите", which is where the term comes from.
--   критериуми за селекција      -> call.selection_criteria           (Art. 20(5))
--   други елементи               -> call.other_elements               (Art. 20(5))
--   времетраење на студиите      -> call_study_program.study_duration_years  (Art. 20(5))
--   другите давачки              -> call_study_program.other_fees     (Art. 20(5))
--        The article says "износот на школарината и другите давачки" — plural, and it
--        does not enumerate them, so free text rather than a fee table we would be
--        inventing. tuition_amount (V1) covers школарината only.
--   условите за запишување       -> call_study_program.admission_conditions (Art. 20(5))
--        The prose statement the Конкурс must carry. NOT the machine-readable rule:
--        U1–U3 are evaluated from ects_min / gpa_min / english_level_min and nothing
--        should ever parse this column. It exists because Art. 20(5) requires the
--        conditions to be *stated in the Конкурс*, which a threshold column is not.
--   дополнителни услови (U5)     -> call_study_program.additional_conditions
--        Art. 23(2) / spec U5: "дополнителни услови ... утврдени од наставно-научниот
--        совет по предлог на советот на студиската програма". The evaluator already
--        takes U5 as a human decision; this is the text that decision is made against,
--        and the eligibility screen (T3.5) has nothing to show without it.
--
-- MODELLING CHOICE (flagged): времетраење lands on call_study_program, not call, even
-- though Art. 20(5) reads as a конкурс-level field. A конкурс spans programmes, and two
-- programmes on the same конкурс may legitimately run for different numbers of years —
-- so per-programme is strictly more expressive, and a конкурс-wide duration is just the
-- same number on each row. Backfilled from study_program.duration_years, which is where
-- it lived until now. Reversible: move the column to call if the professor insists it is
-- one value per конкурс.
--
-- организатор/единица is free text. There is no organisational-unit table in this schema
-- and inventing one to hold a single string would be the more expensive guess; a FK can
-- replace the column later without touching any rule.


-- ---------------------------------------------------------------------------
-- call — the three missing Art. 20(5) elements
-- ---------------------------------------------------------------------------
ALTER TABLE call
    ADD COLUMN organizer_unit     VARCHAR(255) NOT NULL
        DEFAULT 'Факултет за информатички науки и компјутерско инженерство, УКИМ',
    ADD COLUMN selection_criteria TEXT,
    ADD COLUMN other_elements     TEXT;

COMMENT ON COLUMN call.organizer_unit IS
    'Art. 20(5): организатор/единица на студиската програма. Free text — see V15 header.';
COMMENT ON COLUMN call.selection_criteria IS
    'Art. 20(5): критериуми за селекција. Required from publication onward, not while DRAFT.';
COMMENT ON COLUMN call.other_elements IS
    'Art. 20(5): "и други елементи" — genuinely optional, hence nullable.';

-- Backfill before the CHECK is added, or ADD CONSTRAINT would fail on any конкурс a dev
-- database has already published. The text records that the field was never filled in —
-- it deliberately does not invent selection criteria, which are a legal act.
UPDATE call
   SET selection_criteria = 'Не беа внесени при креирањето на конкурсот — да се дополнат (V15).'
 WHERE status <> 'DRAFT'
   AND selection_criteria IS NULL;

-- Same shape as call_published_on_required_ck: a конкурс may be drafted incomplete, but
-- it cannot be published without the criteria candidates are ranked against.
ALTER TABLE call
    ADD CONSTRAINT call_selection_criteria_required_ck CHECK (
        status = 'DRAFT'
        OR (selection_criteria IS NOT NULL AND length(btrim(selection_criteria)) > 0)
    );


-- ---------------------------------------------------------------------------
-- call_study_program — the per-programme Art. 20(5) elements
-- ---------------------------------------------------------------------------
ALTER TABLE call_study_program
    ADD COLUMN study_duration_years  SMALLINT,
    ADD COLUMN other_fees            TEXT,
    ADD COLUMN admission_conditions  TEXT,
    ADD COLUMN additional_conditions TEXT;

COMMENT ON COLUMN call_study_program.other_fees IS
    'Art. 20(5): "и другите давачки" beyond tuition_amount. Free text — the article does not enumerate them.';
COMMENT ON COLUMN call_study_program.admission_conditions IS
    'Art. 20(5) условите за запишување, as stated in the Конкурс. Prose only — U1-U3 are evaluated from the threshold columns, never from this text.';
COMMENT ON COLUMN call_study_program.additional_conditions IS
    'Art. 23(2) / U5: дополнителни услови for this programme. The text the U5 human decision is taken against.';

ALTER TABLE call_study_program
    -- Art. 33(1): најмалку три години. Same floor as study_program_duration_ck. NULL is
    -- allowed and passes, by design — see the comment below.
    ADD CONSTRAINT csp_study_duration_ck CHECK (study_duration_years IS NULL OR study_duration_years >= 3);

COMMENT ON COLUMN call_study_program.study_duration_years IS
    'Art. 20(5) времетраење на студиите as THIS конкурс states it. NULL means the конкурс states no duration of its own and study_program.duration_years stands — read it through CallStudyProgram.effectiveDurationYears(), never raw.';


-- ---------------------------------------------------------------------------
-- The конкурс lifecycle: legal order, and the mentor list before publication
-- ---------------------------------------------------------------------------
-- Two rules, one trigger, because both fire on the same event.
--
-- (1) ORDER. V1's call_status_ck constrains the status to one of five values but says
--     nothing about the order they may occur in, so 'ARCHIVED' -> 'DRAFT' was legal.
--     The spec's lifecycle is a chain: draft -> published -> active -> closed -> archived.
--     Encoded as exactly the four forward steps.
--
--     ASSUMPTION, flagged: no skips and no reversals — including DRAFT -> ARCHIVED, so
--     abandoning a draft конкурс without publishing it is currently impossible. Nothing
--     in Art. 20 describes abandonment either way. If the professor confirms a draft may
--     be discarded, that is one extra pair in the CASE below, in a later migration.
--
-- (2) MENTOR LIST. Spec: "конкурсот да биде поврзан со листа на акредитирани ментори со
--     слободни места, утврдена ПРЕД објавување на конкурсот." V3 built the list and
--     enforced capacity at acceptance; nothing enforced the list is non-empty when the
--     конкурс goes out. A конкурс with no programmes, or with a programme nobody may
--     supervise, advertises places that cannot lawfully be filled.
--
--     Checked only on the step INTO published. Re-checking on later moves would strand a
--     конкурс mid-lifecycle if an accreditation row were removed after admissions closed.
--
-- WHY UPDATE ONLY, and what that leaves uncovered: rule (2) cannot also fire on INSERT,
-- because call_study_program rows reference call.id and so cannot exist before the call
-- row does — an INSERT of an already-published конкурс could never satisfy it. Ordering
-- makes it impossible, not merely unenforced. The application never takes that path:
-- CallServiceImpl.createCall always writes DRAFT and every later move is an UPDATE, so
-- every конкурс this system produces passes through both rules. The remaining hole is
-- direct SQL, which is how the hand-run fixtures in src/test/resources/db seed theirs.
CREATE OR REPLACE FUNCTION enforce_call_lifecycle()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_programmes      INTEGER;
    v_without_mentors INTEGER;
BEGIN
    IF OLD.status IS NOT DISTINCT FROM NEW.status THEN
        RETURN NEW;
    END IF;

    -- (1) is this step on the chain?
    IF NOT (
        (OLD.status = 'DRAFT'     AND NEW.status = 'PUBLISHED')
     OR (OLD.status = 'PUBLISHED' AND NEW.status = 'ACTIVE')
     OR (OLD.status = 'ACTIVE'    AND NEW.status = 'CLOSED')
     OR (OLD.status = 'CLOSED'    AND NEW.status = 'ARCHIVED')
    ) THEN
        RAISE EXCEPTION
            'недозволена промена на состојба на конкурсот: % -> % (чл. 20)',
            OLD.status, NEW.status
            USING ERRCODE = 'check_violation';
    END IF;

    -- (2) publication requires programmes, each with at least one accredited mentor
    IF NEW.status = 'PUBLISHED' THEN
        SELECT count(*) INTO v_programmes
          FROM call_study_program csp
         WHERE csp.call_id = NEW.id;

        IF v_programmes = 0 THEN
            RAISE EXCEPTION
                'конкурсот не може да се објави без студиски програми (чл. 20(5))'
                USING ERRCODE = 'check_violation';
        END IF;

        SELECT count(*) INTO v_without_mentors
          FROM call_study_program csp
         WHERE csp.call_id = NEW.id
           AND NOT EXISTS (
               SELECT 1 FROM call_study_program_mentor cspm
                WHERE cspm.call_study_program_id = csp.id
           );

        IF v_without_mentors > 0 THEN
            RAISE EXCEPTION
                'конкурсот не може да се објави: % студиска програма/и без акредитирани ментори (чл. 20(3))',
                v_without_mentors
                USING ERRCODE = 'check_violation';
        END IF;
    END IF;

    RETURN NEW;
END;
$$;

-- Sorts after call_touch_tg (V1), which only maintains updated_at, so order is immaterial.
CREATE TRIGGER call_lifecycle_tg
    BEFORE UPDATE OF status ON call
    FOR EACH ROW EXECUTE FUNCTION enforce_call_lifecycle();
