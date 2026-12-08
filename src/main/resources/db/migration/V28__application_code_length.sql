-- V28__application_code_length.sql
--
-- Art. 26(3): published lists show the шифра/код, never the name. The code is generated as
-- <programme>-YYYY-XXXXXX (CandidateApplicationServiceImpl, AdminServiceImpl), and the
-- programme part is study_program.code, which V1 allows up to 32 characters. V1 gave
-- application_code only 16, so every programme code of five characters or more made every
-- submission fail — surfaced to the candidate as "transition rejected" (TX.16).
--
-- 32 + "-YYYY-" (6) + 6 = 44.
--
-- PostgreSQL refuses to change the type of a column that a view reads or a trigger is
-- declared on. Both dependants are dropped and recreated exactly as they were:
--   * published_admission_list (V7) selects the column;
--   * application_code_immutable_tg (V1) is BEFORE UPDATE OF application_code. Its function,
--     enforce_application_code_immutable(), is untouched — the шифра stays write-once.

DROP VIEW published_admission_list;
DROP TRIGGER application_code_immutable_tg ON application;

ALTER TABLE application ALTER COLUMN application_code TYPE VARCHAR(44);

-- Unchanged from V1.
CREATE TRIGGER application_code_immutable_tg
    BEFORE UPDATE OF application_code ON application
    FOR EACH ROW EXECUTE FUNCTION enforce_application_code_immutable();

-- Unchanged from V7: шифра/код and rank only. No candidate name, no identity. The
-- code↔identity mapping is reachable solely through the base tables, which are the
-- council-restricted surface.
CREATE VIEW published_admission_list AS
SELECT al.id                 AS list_id,
       al.call_study_program_id,
       al.list_type,
       al.published_at,
       a.application_code,
       ale.rank
FROM admission_list al
JOIN admission_list_entry ale ON ale.admission_list_id = al.id
JOIN application a            ON a.id = ale.application_id
WHERE al.published = TRUE
ORDER BY al.id, ale.rank NULLS LAST, a.application_code;

COMMENT ON VIEW published_admission_list IS 'Anonymised published list: шифра/код + rank only, never a name (Art. 26(3), invariant 1).';
