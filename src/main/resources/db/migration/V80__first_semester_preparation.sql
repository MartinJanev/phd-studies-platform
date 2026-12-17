-- Year 1, semester I: optional material shared directly with the assigned mentor.
-- No event, conference submission, or ECTS are created by sharing a file.
CREATE TABLE preparation_material (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id BIGINT NOT NULL,
    mentor_id BIGINT NOT NULL,
    shared_by VARCHAR(255) NOT NULL,
    shared_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    file_name VARCHAR(512) NOT NULL,
    content_type VARCHAR(64) NOT NULL,
    storage_ref VARCHAR(1024) NOT NULL,
    CONSTRAINT preparation_student_fk FOREIGN KEY (student_id) REFERENCES doctoral_student(id) ON DELETE CASCADE,
    CONSTRAINT preparation_mentor_fk FOREIGN KEY (mentor_id) REFERENCES mentor(id),
    CONSTRAINT preparation_format_fk FOREIGN KEY (content_type) REFERENCES allowed_document_format(content_type)
);
CREATE INDEX preparation_student_ix ON preparation_material(student_id);
CREATE INDEX preparation_mentor_ix ON preparation_material(mentor_id);

CREATE FUNCTION check_preparation_share() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    -- Keep the recipient and the semester stable while saving the share.
    PERFORM 1 FROM doctoral_student s
        JOIN application a ON a.id = s.application_id
        JOIN app_user u ON u.candidate_id = a.candidate_id
        JOIN app_user m ON m.mentor_id = a.proposed_mentor_id
        WHERE s.id = NEW.student_id AND s.current_semester = 1 AND s.academic_status = 'ENROLLED_DOCTORAL'
          AND u.active AND lower(u.username) = lower(NEW.shared_by)
          AND m.active AND m.mentor_id = NEW.mentor_id
        FOR SHARE OF s, a, u, m;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'violates constraint "preparation_share_tg"'
            USING ERRCODE = 'check_violation', CONSTRAINT = 'preparation_share_tg';
    END IF;
    RETURN NEW;
END; $$;

CREATE TRIGGER preparation_share_tg BEFORE INSERT OR UPDATE ON preparation_material
    FOR EACH ROW EXECUTE FUNCTION check_preparation_share();

-- An existing application returned for correction can still be corrected.
CREATE FUNCTION check_first_conference_semester() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT FROM activity_definition d WHERE d.id = NEW.definition_id
               AND d.kind = 'CONFERENCE' AND d.ordinal = 1) THEN
        PERFORM 1 FROM doctoral_student WHERE id = NEW.doctoral_student_id
            AND current_semester >= 2 FOR SHARE;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'violates constraint "first_conference_semester_tg"'
                USING ERRCODE = 'check_violation', CONSTRAINT = 'first_conference_semester_tg';
        END IF;
    END IF;
    RETURN NEW;
END; $$;
CREATE TRIGGER first_conference_semester_tg BEFORE UPDATE OF status ON activity_submission
    FOR EACH ROW WHEN (OLD.status = 'DRAFT' AND NEW.status = 'SUBMITTED')
    EXECUTE FUNCTION check_first_conference_semester();
