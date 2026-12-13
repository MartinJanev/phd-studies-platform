-- Art. 42 (semesters I–VI), 76–79 (extensions and interruptions). Record the
-- actual semester, without inferring progression from the passage of time.
-- Existing files need confirmation. Only new enrolments start in semester I.
ALTER TABLE doctoral_student
    ADD COLUMN current_semester smallint,
    ADD CONSTRAINT student_semester_range_ck CHECK (current_semester BETWEEN 1 AND 6);
ALTER TABLE doctoral_student
    ALTER COLUMN current_semester SET DEFAULT 1,
    ADD COLUMN current_study_year smallint GENERATED ALWAYS AS ((current_semester + 1) / 2) STORED;

CREATE TABLE student_semester_change (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id bigint NOT NULL,
    from_semester smallint,
    to_semester smallint NOT NULL,
    actor_user varchar(255) NOT NULL,
    actor_role varchar(32) NOT NULL,
    note text NOT NULL,
    changed_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT student_semester_change_student_fk FOREIGN KEY (student_id)
        REFERENCES doctoral_student(id) ON DELETE CASCADE
);
CREATE INDEX student_semester_change_student_ix ON student_semester_change(student_id);

CREATE FUNCTION record_student_semester() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    acting_role text := current_setting('app.actor_role', true);
    actor text := current_setting('app.actor_user', true);
    reason text := NULLIF(btrim(current_setting('app.transition_note', true)), '');
BEGIN
    IF NEW.current_semester IS NOT DISTINCT FROM OLD.current_semester THEN RETURN NEW; END IF;
    IF NEW.current_semester IS NULL OR reason IS NULL
       OR OLD.academic_status <> 'ENROLLED_DOCTORAL' OR NEW.academic_status <> 'ENROLLED_DOCTORAL'
       OR NOT EXISTS (
           SELECT 1 FROM app_user u
           JOIN application a ON a.id = NEW.application_id
           JOIN call_study_program p ON p.id = a.call_study_program_id
           WHERE lower(u.username) = lower(actor) AND u.active
             AND acting_role IN ('COORDINATOR','SP_COUNCIL','SYSTEM_ADMIN')
             AND (u.role = acting_role OR u.can_act_as_any_role)
             AND actor_may_act_on_programme(acting_role, actor, p.study_program_id)
       ) THEN
        RAISE EXCEPTION 'violates constraint "student_semester_guard_tg"'
            USING ERRCODE = 'check_violation', CONSTRAINT = 'student_semester_guard_tg';
    END IF;
    INSERT INTO student_semester_change(student_id, from_semester, to_semester, actor_user, actor_role, note)
    VALUES (NEW.id, OLD.current_semester, NEW.current_semester, actor, acting_role, reason);
    RETURN NEW;
END; $$;

CREATE TRIGGER student_semester_guard_tg BEFORE UPDATE OF current_semester ON doctoral_student
    FOR EACH ROW EXECUTE FUNCTION record_student_semester();
