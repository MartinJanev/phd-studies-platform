-- V14__document_type_order.sql
--
-- Give document types an explicit display order.
--
-- Without one, screens showed them in whatever order the database happened to return,
-- which is not guaranteed to be stable and did not match the checklist above the upload
-- form. Ordering is data, not code, so the team can reorder or insert a type without
-- touching a template.
--
-- The sequence follows the specification's minimal list (Art. 25), with the two the demo
-- marks mandatory first and "други документи" last.

ALTER TABLE document_type
    ADD COLUMN sort_order SMALLINT;

UPDATE document_type SET sort_order = CASE code
    WHEN 'APPLICATION_FORM' THEN 1   -- пријава
    WHEN 'CV'               THEN 2   -- CV
    WHEN 'DIPLOMA'          THEN 3   -- дипломи/уверенија
    WHEN 'ECTS_PROOF'       THEN 4   -- доказ за ЕКТС или еквивалент
    WHEN 'TRANSCRIPT'       THEN 5   -- уверение за оценки/просек
    WHEN 'ENGLISH_PROOF'    THEN 6   -- доказ за англиски јазик
    WHEN 'MENTOR_CONSENT'   THEN 7   -- согласност од ментор (ако е барана)
    WHEN 'OTHER'            THEN 8   -- други документи утврдени во конкурсот
END;

ALTER TABLE document_type
    ALTER COLUMN sort_order SET NOT NULL,
    ADD CONSTRAINT document_type_sort_order_uq UNIQUE (sort_order);

COMMENT ON COLUMN document_type.sort_order IS
    'Display order on the upload form and the required-document checklist (Art. 25 list order).';
