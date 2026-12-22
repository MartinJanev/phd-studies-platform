-- PSF-74: confirmed payments in the student file.
--
-- Art. 88(1): „Студентите запишани на докторски студии плаќаат школарина.“ Art. 74(3) and 76(6)
-- add the re-enrolment fees. The Правилник does not say how a payment is proven; the служба keeps
-- the матична книга (Art. 89), so the служба records a payment once it has confirmed it (an
-- уплатница or a bank statement). Nothing else is a payment here: not the fee schedule
-- (call_study_program.tuition_amount) and not a student's claim. Collecting money is out of scope.
-- Assumption, open-regulatory-questions.md #28.

-- Who may record what in the student file, as data (rule 2: no hardcoded role). V82 adds the
-- course results.
CREATE TABLE student_record_keeper (
    record     VARCHAR(16) NOT NULL,
    actor_role VARCHAR(32) NOT NULL,
    CONSTRAINT student_record_keeper_pk PRIMARY KEY (record, actor_role),
    CONSTRAINT student_record_keeper_role_fk FOREIGN KEY (actor_role) REFERENCES actor_role (code)
);
COMMENT ON TABLE student_record_keeper IS
    'Which acting role may record which kind of entry in the student file (PAYMENT, COURSE_RESULT). The guards read it.';
INSERT INTO student_record_keeper (record, actor_role) VALUES ('PAYMENT', 'ADMIN_OFFICE');

-- The acting role, when it may keep this record; otherwise the named constraint is violated.
CREATE FUNCTION record_keeper(p_record text, p_constraint text) RETURNS text LANGUAGE plpgsql STABLE AS $$
DECLARE
    v_role text := current_setting('app.actor_role', true);
BEGIN
    IF coalesce(current_setting('app.actor_user', true), '') = ''
       OR NOT EXISTS (SELECT 1 FROM student_record_keeper WHERE record = p_record AND actor_role = v_role) THEN
        RAISE EXCEPTION 'violates constraint "%"', p_constraint
            USING ERRCODE = 'check_violation', CONSTRAINT = p_constraint;
    END IF;
    RETURN v_role;
END; $$;

CREATE TABLE student_payment (
    id                  BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    doctoral_student_id BIGINT        NOT NULL,
    purpose             VARCHAR(16)   NOT NULL,
    semester            SMALLINT,               -- the semester of study it pays for
    description         VARCHAR(255),           -- what an OTHER payment was for
    amount              NUMERIC(10,2) NOT NULL,
    currency            CHAR(3)       NOT NULL DEFAULT 'MKD',
    paid_on             DATE          NOT NULL,
    reference           VARCHAR(64)   NOT NULL, -- the уплатница or bank statement number
    recorded_by         VARCHAR(255)  NOT NULL,
    recorded_role       VARCHAR(32)   NOT NULL,
    recorded_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT student_payment_student_fk
        FOREIGN KEY (doctoral_student_id) REFERENCES doctoral_student (id) ON DELETE RESTRICT,
    CONSTRAINT student_payment_role_fk FOREIGN KEY (recorded_role) REFERENCES actor_role (code),
    CONSTRAINT student_payment_purpose_ck CHECK (purpose IN ('SEMESTER_FEE', 'OTHER')),
    CONSTRAINT student_payment_semester_ck CHECK (semester BETWEEN 1 AND 6),
    CONSTRAINT student_payment_what_ck CHECK (CASE purpose WHEN 'SEMESTER_FEE' THEN semester IS NOT NULL
                                              ELSE btrim(coalesce(description, '')) <> '' END),
    CONSTRAINT student_payment_amount_ck CHECK (amount > 0),
    CONSTRAINT student_payment_currency_ck CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT student_payment_reference_ck CHECK (btrim(reference) <> ''),
    -- The same уплатница entered twice is one payment.
    CONSTRAINT student_payment_reference_uq UNIQUE (doctoral_student_id, reference)
);
COMMENT ON TABLE student_payment IS
    'PSF-74: a payment the служба has confirmed (Art. 88, 74(3), 76(6)). Never edited; a correction needs app.admin_override.';

-- Records as the acting account, refuses a payment dated in the future, and keeps a recorded
-- payment as it was. A correction is the one manual hatch (V7).
CREATE FUNCTION guard_student_payment() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP <> 'INSERT' THEN
        IF current_setting('app.admin_override', true) = 'true' THEN
            RETURN CASE TG_OP WHEN 'DELETE' THEN OLD ELSE NEW END;
        END IF;
        RAISE EXCEPTION 'violates constraint "student_payment_immutable"'
            USING ERRCODE = 'check_violation', CONSTRAINT = 'student_payment_immutable';
    END IF;
    NEW.recorded_role := record_keeper('PAYMENT', 'student_payment_recorder');
    NEW.recorded_by := current_setting('app.actor_user', true);
    NEW.recorded_at := now();
    IF NEW.paid_on > current_date THEN
        RAISE EXCEPTION 'violates constraint "student_payment_paid_on"'
            USING ERRCODE = 'check_violation', CONSTRAINT = 'student_payment_paid_on';
    END IF;
    RETURN NEW;
END; $$;

CREATE TRIGGER student_payment_guard_tg BEFORE INSERT OR UPDATE OR DELETE ON student_payment
    FOR EACH ROW EXECUTE FUNCTION guard_student_payment();

CREATE INDEX student_payment_student_ix ON student_payment (doctoral_student_id, paid_on DESC);
