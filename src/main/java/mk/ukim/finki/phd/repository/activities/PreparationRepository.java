package mk.ukim.finki.phd.repository.activities;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public class PreparationRepository {
    private final JdbcTemplate jdbc;

    public PreparationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Recipient(long studentId, long mentorId, String mentorName, String programme) {}
    public record Material(long id, String student, String mentor, String programme, String fileName,
                           String contentType, String storageRef, Instant sharedAt) {}

    public List<Recipient> recipients(String username) {
        return jdbc.query("""
                SELECT s.id, m.mentor_id, m.full_name, p.code
                  FROM app_user u JOIN application a ON a.candidate_id = u.candidate_id
                  JOIN doctoral_student s ON s.application_id = a.id
                  JOIN app_user m ON m.mentor_id = a.proposed_mentor_id
                  JOIN call_study_program cp ON cp.id = a.call_study_program_id
                  JOIN study_program p ON p.id = cp.study_program_id
                 WHERE lower(u.username) = lower(?) AND u.active AND m.active
                   AND s.current_semester = 1 AND s.academic_status = 'ENROLLED_DOCTORAL'
                 ORDER BY p.code, s.id
                """, (rs, i) -> new Recipient(rs.getLong("id"), rs.getLong("mentor_id"),
                rs.getString("full_name"), rs.getString("code")), username);
    }

    public void share(Recipient recipient, String username, String name, String type, String ref) {
        jdbc.update("""
                INSERT INTO preparation_material (student_id, mentor_id, shared_by, file_name, content_type, storage_ref)
                VALUES (?, ?, ?, ?, ?, ?)
                """, recipient.studentId(), recipient.mentorId(), username, name, type, ref);
    }

    // Use the same scope for the list and every download. A replacement mentor does not
    // inherit old files, and a former mentor cannot keep using a saved download URL.
    private static final String VISIBLE = """
            SELECT f.*, c.first_name || ' ' || c.last_name AS student_name,
                   prof.first_name || ' ' || prof.last_name AS mentor_name, p.code
              FROM preparation_material f JOIN doctoral_student s ON s.id = f.student_id
              JOIN application a ON a.id = s.application_id JOIN candidate c ON c.id = a.candidate_id
              JOIN call_study_program cp ON cp.id = a.call_study_program_id
              JOIN study_program p ON p.id = cp.study_program_id
              JOIN mentor m ON m.id = f.mentor_id JOIN professor prof ON prof.id = m.professor_id
              JOIN app_user u ON lower(u.username) = lower(?) AND u.active
             WHERE (u.candidate_id = c.id OR (u.mentor_id = f.mentor_id AND a.proposed_mentor_id = f.mentor_id))
            """;

    private static final RowMapper<Material> ROW = (rs, i) ->
            new Material(rs.getLong("id"), rs.getString("student_name"), rs.getString("mentor_name"),
                    rs.getString("code"), rs.getString("file_name"), rs.getString("content_type"),
                    rs.getString("storage_ref"), rs.getTimestamp("shared_at").toInstant());

    public List<Material> visible(String username) {
        return jdbc.query(VISIBLE + " ORDER BY f.shared_at DESC, f.id DESC", ROW, username);
    }

    public Optional<Material> visible(String username, long id) {
        return jdbc.query(VISIBLE + " AND f.id = ?", ROW, username, id)
                .stream().findFirst();
    }
}
