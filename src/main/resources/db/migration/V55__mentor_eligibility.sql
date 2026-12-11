-- V55__mentor_eligibility.sql
--
-- RC.18. Who may be a mentor.
--
--   Art. 45(1)  „Ментор на докторски труд може да биде редовен или вонреден професор ...
--               вработен на Универзитетот, редовен или вонреден професор чиј работен однос
--               е во мирување или редовен професор во пензија“.
--   Art. 45(2)  the mentor is accredited „од страна на Одборот за акредитација“.
--
-- Until now professor.title was free text and mentor had only `active`, so nothing could
-- tell a доцент or a retired вонреден професор from an eligible mentor. Three changes:
--
-- 1. professor.academic_rank (наставно-научно звање) and professor.retired. Art. 45(1) turns on
--    exactly these two: редовен or вонреден, and retired only for a редовен. Employment
--    „во мирување“ is eligible for both ranks, so it needs no column. NULL rank = not
--    recorded (Табела 7.1 of the elaborate gives none).
--
-- 2. mentor.accreditation_decision_no / _date: the Одбор's решение, as Табела 8.1 of the
--    elaborate lists it. Nullable: nine of the 46 in Табела 8.1 have none. They are kept
--    as accredited, because the table lists them as such (open question #20).
--
-- 3. call_study_program_mentor_eligibility_tg: a mentor whose recorded rank Art. 45(1)
--    excludes cannot be put on a конкурс's list (Art. 46). A rank not recorded passes, for
--    the same reason as (2) (open question #20).
--    ponytail: checked when the list is made; a rank changed afterwards (a вонреден
--    професор who retires mid-конкурс) is not re-checked. A trigger on professor would.
--
-- Not covered: „од соодветната научна област“ (no data), and Art. 13(3), the раководител
-- from the accredited mentors — the раководител is a role (HEAD), not a person here (open
-- question #4).
--
-- The seed is Табела 8.1 of the elaborate (kni_doktorski_elaborat.pdf, pp. 25–26), with
-- the names split as V23 split them. Three mentors there are not in Табела 7.1 and are
-- added as professors.

ALTER TABLE professor
    ADD COLUMN academic_rank VARCHAR(16),
    ADD COLUMN retired BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT professor_academic_rank_ck CHECK (academic_rank IN ('FULL', 'ASSOCIATE', 'ASSISTANT'));

COMMENT ON COLUMN professor.academic_rank IS
    'Наставно-научно звање: FULL редовен, ASSOCIATE вонреден, ASSISTANT доцент професор. NULL = not recorded. Art. 45(1).';
COMMENT ON COLUMN professor.retired IS 'Во пензија. Art. 45(1): only a retired редовен професор may still be a mentor.';

ALTER TABLE mentor
    ADD COLUMN accreditation_decision_no   VARCHAR(64),
    ADD COLUMN accreditation_decision_date DATE,
    ADD CONSTRAINT mentor_accreditation_decision_ck CHECK (
        (accreditation_decision_no IS NULL) = (accreditation_decision_date IS NULL));

COMMENT ON COLUMN mentor.accreditation_decision_no IS
    'Art. 45(2): број на решението на Одборот за акредитација. NULL where the elaborate gives none.';


-- Табела 8.1 --------------------------------------------------------------------------------
CREATE TEMP TABLE tabela_8_1 (first_name, last_name, rank, retired, decision_no, decision_date) AS
VALUES
    ('Смиле',      'Марковски',          'FULL',      TRUE,  '12-108,144/2', DATE '2013-10-14'),
    ('Маргита',    'Кон-Поповска',       'FULL',      TRUE,  '07-438/3',     DATE '2011-12-12'),
    ('Данчо',      'Давчев',             'FULL',      TRUE,  '07-438/3',     DATE '2011-12-12'),
    ('Љупчо',      'Коцарев',            'FULL',      TRUE,  '12-104/2',     DATE '2012-02-10'),
    ('Жанета',     'Попеска',            'FULL',      TRUE,  '12-108,144/2', DATE '2013-10-14'),
    ('Марјан',     'Гушев',              'FULL',      FALSE, '07-438/3',     DATE '2011-12-12'),
    ('Катерина',   'Здравкова',          'FULL',      FALSE, '07-438/3',     DATE '2011-12-12'),
    ('Сузана',     'Лошковска',          'FULL',      FALSE, '07-438/3',     DATE '2011-12-12'),
    ('Коста',      'Митрески',           'FULL',      FALSE, '07-438/3',     DATE '2011-12-12'),
    ('Верица',     'Бакева',             'FULL',      FALSE, '07-438/3',     DATE '2011-12-12'),
    ('Владимир',   'Трајковиќ',          'FULL',      FALSE, '07-438/3',     DATE '2011-12-12'),
    ('Ана',        'Мадевска Богданова', 'FULL',      FALSE, '07-438/3',     DATE '2011-12-12'),
    ('Дејан',      'Ѓорѓевиќ',           'FULL',      FALSE, '07-438/3',     DATE '2011-12-12'),
    ('Димитар',    'Трајанов',           'FULL',      FALSE, '07-438/3',     DATE '2011-12-12'),
    ('Андреа',     'Кулаков',            'FULL',      FALSE, '07-438/3',     DATE '2011-12-12'),
    ('Љупчо',      'Антовски',           'FULL',      FALSE, '12-108,144/2', DATE '2013-10-14'),
    ('Марија',     'Михова',             'FULL',      FALSE, '12-108,144/2', DATE '2013-10-14'),
    ('Слободан',   'Калајџиски',         'FULL',      FALSE, '12-108,144/2', DATE '2013-10-14'),
    ('Невена',     'Ацковска',           'FULL',      FALSE, '12-85/2',      DATE '2014-08-25'),
    ('Горан',      'Велинов',            'FULL',      FALSE, '12-85/2',      DATE '2014-08-25'),
    ('Анастас',    'Мишев',              'FULL',      FALSE, '12-133/2',     DATE '2014-11-14'),
    ('Соња',       'Филипоска',          'FULL',      FALSE, '12-133/2',     DATE '2014-11-14'),
    ('Иван',       'Чорбев',             'FULL',      FALSE, '12-133/2',     DATE '2014-11-14'),
    ('Ласко',      'Баснарков',          'FULL',      FALSE, '1409-200/10',  DATE '2019-05-17'),
    ('Боро',       'Јакимовски',         'FULL',      FALSE, '1409-200/2',   DATE '2019-05-17'),
    ('Весна',      'Димитрова',          'FULL',      FALSE, '1409-200/9',   DATE '2019-05-17'),
    ('Гоце',       'Арменски',           'FULL',      FALSE, NULL,           NULL),
    ('Соња',       'Гиевска',            'FULL',      FALSE, '1409-200/4',   DATE '2019-09-17'),
    ('Дејан',      'Спасов',             'FULL',      FALSE, NULL,           NULL),
    ('Ивица',      'Димитровски',        'FULL',      FALSE, '1409-200/6',   DATE '2019-05-17'),
    ('Игор',       'Мишковски',          'FULL',      FALSE, '1409-184/2',   DATE '2018-07-26'),
    ('Ѓорѓи',      'Маџаров',            'FULL',      FALSE, '1409-200/8',   DATE '2019-05-17'),
    ('Смилка',     'Јанвеска Саркањац',  'FULL',      FALSE, '1409-200/7',   DATE '2019-05-17'),
    ('Вангел',     'Ајановски',          'ASSOCIATE', FALSE, NULL,           NULL),
    ('Миле',       'Јованов',            'ASSOCIATE', FALSE, '1409-200/3',   DATE '2019-05-17'),
    ('Билјана',    'Стојкоска Ристеска', 'ASSOCIATE', FALSE, '1409-200/11',  DATE '2019-05-17'),
    ('Кире',       'Триводалиев',        'ASSOCIATE', FALSE, NULL,           NULL),
    ('Георгина',   'Мирчева',            'ASSOCIATE', FALSE, NULL,           NULL),
    ('Магдалена',  'Костоска Ѓорчевска', 'ASSOCIATE', FALSE, '08-423/4',     DATE '2021-08-23'),
    ('Александра', 'Поповска Митровиќ',  'ASSOCIATE', FALSE, '04-426/7',     DATE '2021-07-05'),
    ('Наташа',     'Илиевска',           'ASSOCIATE', FALSE, NULL,           NULL),
    ('Билјана',    'Тојтовска Рибарски', 'ASSOCIATE', FALSE, '08-426/5',     DATE '2021-03-18'),
    ('Андреја',    'Наумоски',           'ASSOCIATE', FALSE, '1409-200/5',   DATE '2019-05-17'),
    ('Панче',      'Рибарски',           'ASSOCIATE', FALSE, NULL,           NULL),
    ('Христина',   'Михајлоска',         'ASSOCIATE', FALSE, NULL,           NULL),
    ('Иван',       'Китановски',         'ASSOCIATE', FALSE, NULL,           NULL);

-- Keyed on the name pair, as V23 is: the elaborate gives no other identifier.
INSERT INTO professor (title, first_name, last_name)
SELECT 'д-р', t.first_name, t.last_name
  FROM tabela_8_1 t
 WHERE NOT EXISTS (SELECT 1 FROM professor p
                    WHERE p.first_name = t.first_name AND p.last_name = t.last_name);

UPDATE professor p
   SET academic_rank = t.rank, retired = t.retired
  FROM tabela_8_1 t
 WHERE p.first_name = t.first_name AND p.last_name = t.last_name;

-- A mentor row that already exists (the dev demo mentor) gets the decision, not a twin.
INSERT INTO mentor (professor_id, accreditation_decision_no, accreditation_decision_date)
SELECT p.id, t.decision_no, t.decision_date
  FROM tabela_8_1 t
  JOIN professor p ON p.first_name = t.first_name AND p.last_name = t.last_name
ON CONFLICT (professor_id) DO UPDATE
   SET accreditation_decision_no   = EXCLUDED.accreditation_decision_no,
       accreditation_decision_date = EXCLUDED.accreditation_decision_date;

DROP TABLE tabela_8_1;


-- The guard ---------------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION enforce_mentor_eligibility()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_rank    VARCHAR(16);
    v_retired BOOLEAN;
BEGIN
    IF TG_OP = 'UPDATE' AND NEW.mentor_id = OLD.mentor_id THEN
        RETURN NEW;                       -- V27: Hibernate names every column
    END IF;

    SELECT p.academic_rank, p.retired INTO v_rank, v_retired
      FROM mentor m JOIN professor p ON p.id = m.professor_id
     WHERE m.id = NEW.mentor_id;

    IF v_rank = 'ASSISTANT' OR (v_rank = 'ASSOCIATE' AND v_retired) THEN
        RAISE EXCEPTION
            'чл. 45 ст. 1: ментор може да биде редовен или вонреден професор, или редовен професор во пензија (ментор %)',
            NEW.mentor_id
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER call_study_program_mentor_eligibility_tg
    BEFORE INSERT OR UPDATE OF mentor_id ON call_study_program_mentor
    FOR EACH ROW EXECUTE FUNCTION enforce_mentor_eligibility();
