package mk.ukim.finki.phd.repository.enrollment;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.HashSet;

/**
 * The student file's records that the служба keeps: confirmed payments (PSF-74, V81). The
 * database decides who may record them ({@code student_record_keeper}) and stamps who did.
 */
@Repository
public class StudentRecordsRepository {
    private final JdbcTemplate jdbc;

    public StudentRecordsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Student(long id, String name, String matriculation, String programme, Short semester,
                          String status) {}
    public record Payment(long id, String purpose, Short semester, String description, BigDecimal amount,
                          String currency, LocalDate paidOn, String reference, String recordedBy,
                          Instant recordedAt) {}
    public record NewPayment(String purpose, Short semester, String description, BigDecimal amount,
                             String currency, @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paidOn,
                             String reference) {}

    private static final String STUDENTS = """
            SELECT s.id, c.first_name || ' ' || c.last_name AS name, s.matriculation_number, p.code,
                   s.current_semester, s.academic_status
              FROM doctoral_student s JOIN application a ON a.id = s.application_id
              JOIN candidate c ON c.id = a.candidate_id
              JOIN call_study_program cp ON cp.id = a.call_study_program_id
              JOIN study_program p ON p.id = cp.study_program_id
            """;
    private static final RowMapper<Student> STUDENT = (rs, i) -> new Student(rs.getLong("id"), rs.getString("name"),
            rs.getString("matriculation_number"), rs.getString("code"), rs.getObject("current_semester", Short.class),
            rs.getString("academic_status"));

    public List<Student> students() {
        return jdbc.query(STUDENTS + " ORDER BY c.last_name, c.first_name, s.id", STUDENT);
    }

    public Optional<Student> student(long id) {
        return jdbc.query(STUDENTS + " WHERE s.id = ?", STUDENT, id).stream().findFirst();
    }

    /** The records this acting role may keep, from the same table the guards read. */
    public Set<String> keptBy(String role) {
        return new HashSet<>(jdbc.queryForList(
                "SELECT record FROM student_record_keeper WHERE actor_role = ?", String.class, role));
    }

    private static final String PAYMENTS = """
            SELECT f.* FROM student_payment f
            """;
    private static final RowMapper<Payment> PAYMENT = (rs, i) -> new Payment(rs.getLong("id"),
            rs.getString("purpose"), rs.getObject("semester", Short.class), rs.getString("description"),
            rs.getBigDecimal("amount"), rs.getString("currency"), rs.getObject("paid_on", LocalDate.class),
            rs.getString("reference"), rs.getString("recorded_by"), rs.getTimestamp("recorded_at").toInstant());
    private static final String NEWEST_FIRST = " ORDER BY f.paid_on DESC, f.id DESC";

    public List<Payment> payments(long studentId) {
        return jdbc.query(PAYMENTS + " WHERE f.doctoral_student_id = ?" + NEWEST_FIRST, PAYMENT, studentId);
    }

    /** Every payment in the student files of this account, and nobody else's. */
    public List<Payment> paymentsOf(String username) {
        return jdbc.query(PAYMENTS + """
                  JOIN doctoral_student s ON s.id = f.doctoral_student_id
                  JOIN application a ON a.id = s.application_id
                  JOIN app_user u ON u.candidate_id = a.candidate_id
                 WHERE lower(u.username) = lower(?) AND u.active
                """ + NEWEST_FIRST, PAYMENT, username);
    }

    public void recordPayment(long studentId, NewPayment p) {
        jdbc.update("""
                INSERT INTO student_payment (doctoral_student_id, purpose, semester, description, amount, currency,
                                             paid_on, reference)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, studentId, p.purpose(), p.semester(), p.description(), p.amount(), p.currency(),
                p.paidOn(), p.reference());
    }

    /** {@code SET LOCAL} for the guards, on the transaction's connection. */
    public void actAs(String role, String username) {
        jdbc.queryForObject("SELECT set_config('app.actor_role', ?, true), set_config('app.actor_user', ?, true)",
                (rs, i) -> null, role, username);
    }
}
