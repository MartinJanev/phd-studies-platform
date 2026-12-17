package mk.ukim.finki.phd.repository.enrollment;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The student file's records that the служба keeps: confirmed payments (PSF-74, V81) and course
 * attempts with their grades (RC.17b, V82). The database decides who may record them
 * ({@code student_record_keeper}) and stamps who did.
 */
@Repository
public class StudentRecordsRepository {
    private final JdbcTemplate jdbc;

    public StudentRecordsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Student(long id, String name, String matriculation, String programme, Short semester,
                          String status, BigDecimal totalEcts) {}
    public record Payment(long id, String purpose, Short semester, String description, BigDecimal amount,
                          String currency, LocalDate paidOn, String reference, String recordedBy,
                          Instant recordedAt) {}
    public record NewPayment(String purpose, Short semester, String description, BigDecimal amount,
                             String currency, @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paidOn,
                             String reference) {}

    private static final String STUDENTS = """
            SELECT s.id, c.first_name || ' ' || c.last_name AS name, s.matriculation_number, p.code,
                   s.current_semester, s.academic_status, p.total_ects
              FROM doctoral_student s JOIN application a ON a.id = s.application_id
              JOIN candidate c ON c.id = a.candidate_id
              JOIN call_study_program cp ON cp.id = a.call_study_program_id
              JOIN study_program p ON p.id = cp.study_program_id
            """;
    private static final RowMapper<Student> STUDENT = (rs, i) -> new Student(rs.getLong("id"), rs.getString("name"),
            rs.getString("matriculation_number"), rs.getString("code"), rs.getObject("current_semester", Short.class),
            rs.getString("academic_status"), rs.getBigDecimal("total_ects"));

    public List<Student> students() {
        return jdbc.query(STUDENTS + " ORDER BY c.last_name, c.first_name, s.id", STUDENT);
    }

    public Optional<Student> student(long id) {
        return jdbc.query(STUDENTS + " WHERE s.id = ?", STUDENT, id).stream().findFirst();
    }

    /** The student files of this account, and nobody else's. */
    public List<Student> studentsOf(String username) {
        return jdbc.query(STUDENTS + """
                  JOIN app_user u ON u.candidate_id = a.candidate_id
                 WHERE lower(u.username) = lower(?) AND u.active
                 ORDER BY s.id
                """, STUDENT, username);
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

    public record Attempt(long id, int attemptNo, short studySemester, String outcome, Short grade,
                          BigDecimal ectsEarned, String recordRef, String decidedBy, Instant decidedAt) {}

    /** A signed subject and its attempts, oldest first. Enrolling alone earns nothing. */
    public record Course(long enrolmentId, String code, String name, BigDecimal ects, short semester,
                         List<Attempt> attempts) {
        public Attempt last() {
            return attempts.isEmpty() ? null : attempts.get(attempts.size() - 1);
        }

        /** NONE (no attempt recorded yet), ENROLLED, PASSED or NOT_COMPLETED. */
        public String state() {
            return attempts.isEmpty() ? "NONE" : last().outcome();
        }
    }

    public List<Course> courses(long studentId) {
        Map<Long, Course> courses = new LinkedHashMap<>();
        jdbc.query("""
                SELECT e.id AS enrolment_id, c.code, c.name, c.ects, e.semester, t.id AS attempt_id, t.attempt_no,
                       t.study_semester, t.outcome, t.grade, t.ects_earned, t.record_ref, t.decided_by, t.decided_at
                  FROM doctoral_student s
                  JOIN student_course_enrolment e ON e.application_id = s.application_id AND e.signed_at IS NOT NULL
                  JOIN course c ON c.id = e.course_id
                  LEFT JOIN course_attempt t ON t.enrolment_id = e.id
                 WHERE s.id = ?
                 ORDER BY e.semester, c.code NULLS LAST, c.name, e.id, t.attempt_no
                """, rs -> {
            long enrolmentId = rs.getLong("enrolment_id");
            Course course = courses.get(enrolmentId);
            if (course == null) {
                course = new Course(enrolmentId, rs.getString("code"), rs.getString("name"), rs.getBigDecimal("ects"),
                        rs.getShort("semester"), new ArrayList<>());
                courses.put(enrolmentId, course);
            }
            if (rs.getObject("attempt_no") != null) {
                course.attempts().add(new Attempt(rs.getLong("attempt_id"), rs.getInt("attempt_no"), rs.getShort("study_semester"),
                        rs.getString("outcome"), rs.getObject("grade", Short.class), rs.getBigDecimal("ects_earned"),
                        rs.getString("record_ref"), rs.getString("decided_by"),
                        rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant()));
            }
        }, studentId);
        return List.copyOf(courses.values());
    }

    public void decide(long attemptId, String outcome, Short grade, String recordRef) {
        jdbc.update("UPDATE course_attempt SET outcome = ?, grade = ?, record_ref = ? WHERE id = ?",
                outcome, grade, recordRef, attemptId);
    }

    /** A new attempt; the guard numbers it and places it in a semester (V82). */
    public void attempt(long enrolmentId, String outcome, Short grade, String recordRef) {
        jdbc.update("INSERT INTO course_attempt (enrolment_id, outcome, grade, record_ref) VALUES (?, ?, ?, ?)",
                enrolmentId, outcome, grade, recordRef);
    }

    /**
     * An Art. 42 obligation, shared by every programme (V79), and the submission that best describes it:
     * the pass if there is one (a successful retake counts once), otherwise the latest. Withdrawn ones
     * are ignored.
     */
    public record Activity(String kind, String code, short semester, BigDecimal ects, Long submissionId,
                           String status) {
        /** DONE only on PASSED: a reviewed seminar still awaits its outcome and earns nothing yet. */
        public String state() {
            if (status == null) return "OUTSTANDING";
            return switch (status) {
                case "PASSED" -> "DONE";
                case "NOT_PASSED" -> "NOT_PASSED";
                default -> "IN_PROGRESS";
            };
        }
    }

    public List<Activity> activities(long studentId) {
        return jdbc.query("""
                SELECT d.kind, d.code, d.semester, d.ects, sub.id AS submission_id, sub.status
                  FROM doctoral_student s CROSS JOIN activity_definition d
                  LEFT JOIN LATERAL (
                      SELECT x.id, x.status FROM activity_submission x
                       WHERE x.doctoral_student_id = s.id AND x.definition_id = d.id AND x.status <> 'WITHDRAWN'
                       ORDER BY x.status = 'PASSED' DESC, x.id DESC LIMIT 1) sub ON true
                 WHERE s.id = ?
                 ORDER BY d.semester, d.kind DESC, d.ordinal
                """, (rs, i) -> new Activity(rs.getString("kind"), rs.getString("code"), rs.getShort("semester"),
                rs.getBigDecimal("ects"), rs.getObject("submission_id", Long.class), rs.getString("status")), studentId);
    }

    /** Something the student still has to do. FEE names a semester, REENROL a course. */
    public record Reminder(long studentId, String kind, Short semester, String course) {}

    /**
     * PSF-75, from the records only. A semester's tuition with no confirmed payment (V81), and a course
     * not completed and not enrolled again (V82, Art. 74(2)). Each disappears once the служба records
     * the payment or the re-enrolment. Only for a student who is studying.
     */
    public List<Reminder> reminders(String username) {
        return jdbc.query("""
                WITH mine AS (
                    SELECT st.id, st.current_semester, a.id AS application_id
                      FROM app_user u JOIN application a ON a.candidate_id = u.candidate_id
                      JOIN doctoral_student st ON st.application_id = a.id
                     WHERE lower(u.username) = lower(?) AND u.active AND st.academic_status = 'ENROLLED_DOCTORAL')
                SELECT m.id, 'FEE' AS kind, m.current_semester AS semester, NULL AS course, 0 AS sort
                  FROM mine m
                 WHERE m.current_semester IS NOT NULL
                   AND NOT EXISTS (SELECT 1 FROM student_payment f WHERE f.doctoral_student_id = m.id
                                      AND f.purpose = 'SEMESTER_FEE' AND f.semester = m.current_semester)
                UNION ALL
                SELECT m.id, 'REENROL', NULL, concat_ws(' ', c.code, c.name), e.semester
                  FROM mine m JOIN student_course_enrolment e ON e.application_id = m.application_id
                  JOIN course c ON c.id = e.course_id
                  JOIN LATERAL (SELECT t.outcome FROM course_attempt t WHERE t.enrolment_id = e.id
                                 ORDER BY t.attempt_no DESC LIMIT 1) last ON last.outcome = 'NOT_COMPLETED'
                 ORDER BY 1, 5, 4
                """, (rs, i) -> new Reminder(rs.getLong("id"), rs.getString("kind"),
                rs.getObject("semester", Short.class), rs.getString("course")), username);
    }

    /** {@code SET LOCAL} for the guards, on the transaction's connection. */
    public void actAs(String role, String username) {
        jdbc.queryForObject("SELECT set_config('app.actor_role', ?, true), set_config('app.actor_user', ?, true)",
                (rs, i) -> null, role, username);
    }
}
