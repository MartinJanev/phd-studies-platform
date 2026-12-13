package mk.ukim.finki.phd.repository.common;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Read-only projections. The two public lists deliberately have no student or application IDs. */
@Repository
public class HomeRepository {
    private final JdbcTemplate jdbc;

    public HomeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Result(long id, String type, String programme, String programmeEn, String year,
                         LocalDateTime published) {}
    public record Entry(String code, Integer rank) {}

    /** Art. 26(3): even the final list reads its entries exclusively through the anonymised view. */
    public Map<Result, List<Entry>> results() {
        Map<Result, List<Entry>> results = new LinkedHashMap<>();
        jdbc.query("""
                SELECT l.id, l.list_type, p.name, p.name_en, c.academic_year, l.published_at,
                       v.application_code, v.rank
                  FROM admission_list l
                  JOIN call_study_program cp ON cp.id = l.call_study_program_id
                  JOIN study_program p ON p.id = cp.study_program_id
                  JOIN call c ON c.id = cp.call_id
                  LEFT JOIN published_admission_list v ON v.list_id = l.id
                 WHERE l.published AND l.published_at <= now()
                 ORDER BY l.published_at DESC, l.id, v.rank NULLS LAST, v.application_code
                """, rs -> {
            Result list = new Result(rs.getLong("id"), rs.getString("list_type"), rs.getString("name"),
                    rs.getString("name_en"), rs.getString("academic_year"), rs.getTimestamp("published_at").toLocalDateTime());
            List<Entry> entries = results.computeIfAbsent(list, ignored -> new ArrayList<>());
            if (rs.getString("application_code") != null) {
                entries.add(new Entry(rs.getString("application_code"), rs.getObject("rank", Integer.class)));
            }
        });
        return results;
    }

    public record Seminar(String code, String programme, String programmeEn, String year,
                          boolean open, LocalDateTime date, String venue) {}

    public List<Seminar> seminars() {
        return jdbc.query("""
                SELECT d.code, p.name, p.name_en, e.academic_year, e.status = 'OPEN' AS open,
                       CASE WHEN e.status = 'OPEN' THEN e.submission_deadline ELSE e.held_on END AS event_date,
                       CASE WHEN e.status = 'PUBLISHED' THEN e.venue END AS venue
                  FROM activity_event e
                  JOIN activity_definition d ON d.id = e.definition_id
                  JOIN study_program p ON p.id = d.study_program_id
                 WHERE d.kind = 'SEMINAR'
                   AND ((e.status = 'OPEN' AND e.submission_deadline >= now())
                     OR (e.status = 'PUBLISHED' AND e.held_on >= now()))
                 ORDER BY event_date, e.id
                """, (rs, i) -> new Seminar(rs.getString("code"), rs.getString("name"), rs.getString("name_en"),
                rs.getString("academic_year"), rs.getBoolean("open"), rs.getTimestamp("event_date").toLocalDateTime(),
                rs.getString("venue")));
    }

    public record Conference(long id, String code, String programme, String programmeEn, String year,
                             LocalDateTime date, String venue, boolean held) {}
    public record Talk(String speaker, String title) {}

    /** The home page spotlights the next ten days. The full agenda is public as soon as published. */
    public Map<Conference, List<Talk>> conferences(boolean spotlight) {
        Map<Conference, List<Talk>> agendas = new LinkedHashMap<>();
        jdbc.query("""
                SELECT e.id, d.code, p.name, p.name_en, e.academic_year, e.held_on, e.venue, e.status,
                       c.first_name, c.last_name, s.title
                  FROM activity_event e
                  JOIN activity_definition d ON d.id = e.definition_id
                  JOIN study_program p ON p.id = d.study_program_id
                  LEFT JOIN activity_submission s ON s.event_id = e.id AND s.agenda_position IS NOT NULL
                       AND s.status IN ('ACCEPTED', 'PASSED', 'NOT_PASSED')
                  LEFT JOIN doctoral_student st ON st.id = s.doctoral_student_id
                  LEFT JOIN application a ON a.id = st.application_id
                  LEFT JOIN candidate c ON c.id = a.candidate_id
                 WHERE d.kind = 'CONFERENCE' AND e.status IN ('PUBLISHED', 'HELD')
                   AND e.held_on IS NOT NULL
                   AND (NOT ? OR (e.status = 'PUBLISHED' AND e.held_on BETWEEN now() AND now() + interval '10 days'))
                 ORDER BY e.status = 'HELD', CASE WHEN e.status = 'PUBLISHED' THEN e.held_on END,
                          e.held_on DESC, e.id, s.agenda_position
                """, rs -> {
            Conference event = new Conference(rs.getLong("id"), rs.getString("code"), rs.getString("name"),
                    rs.getString("name_en"), rs.getString("academic_year"), rs.getTimestamp("held_on").toLocalDateTime(),
                    rs.getString("venue"), "HELD".equals(rs.getString("status")));
            List<Talk> talks = agendas.computeIfAbsent(event, ignored -> new ArrayList<>());
            if (rs.getString("title") != null) {
                talks.add(new Talk(rs.getString("first_name") + " " + rs.getString("last_name"), rs.getString("title")));
            }
        }, spotlight);
        return agendas;
    }

    public record Student(long id, String name, String programme, Short semester, Short year, String status) {}
    public record Notice(long eventId, String code, String kind, String year, LocalDateTime date,
                         boolean published, Long submissionId, String status) {}

    /** One row per relevant open period or published presentation. Keep the semester visible even when nothing is due. */
    public Map<Student, List<Notice>> notices(long userId) {
        Map<Student, List<Notice>> notices = new LinkedHashMap<>();
        jdbc.query("""
                SELECT st.id, c.first_name, c.last_name, p.code AS programme, st.current_semester,
                       st.current_study_year, st.academic_status, due.*
                  FROM app_user u
                  JOIN application a ON (u.candidate_id = a.candidate_id OR u.mentor_id = a.proposed_mentor_id)
                  JOIN doctoral_student st ON st.application_id = a.id
                  JOIN candidate c ON c.id = a.candidate_id
                  JOIN call_study_program cp ON cp.id = a.call_study_program_id
                  JOIN study_program p ON p.id = cp.study_program_id
                  LEFT JOIN LATERAL (
                      SELECT e.id AS event_id, d.code, d.kind, e.academic_year, e.status = 'PUBLISHED' AS published,
                             CASE WHEN e.status = 'OPEN' THEN e.submission_deadline ELSE e.held_on END AS event_date,
                             CASE WHEN u.candidate_id IS NOT NULL THEN s.id END AS submission_id,
                             CASE WHEN u.mentor_id IS NULL OR s.status <> 'DRAFT' THEN s.status END AS status
                        FROM activity_event e JOIN activity_definition d ON d.id = e.definition_id
                        LEFT JOIN activity_submission s ON s.event_id = e.id AND s.doctoral_student_id = st.id
                             AND s.status <> 'WITHDRAWN'
                       WHERE d.study_program_id = p.id AND st.academic_status = 'ENROLLED_DOCTORAL'
                         AND ((e.status = 'OPEN' AND e.submission_deadline >= now())
                           OR (e.status = 'PUBLISHED' AND e.held_on >= now() AND d.kind = 'CONFERENCE'
                               AND s.status = 'ACCEPTED' AND s.agenda_position IS NOT NULL))
                         AND (st.current_semester >= d.semester OR st.current_semester IS NULL OR s.id IS NOT NULL)
                         AND (d.prerequisite_definition_id IS NULL OR EXISTS (
                             SELECT 1 FROM activity_submission prev
                              WHERE prev.doctoral_student_id = st.id
                                AND prev.definition_id = d.prerequisite_definition_id
                                AND prev.status IN ('REVIEWED','PASSED')))
                         AND NOT EXISTS (
                             SELECT 1 FROM activity_submission other
                              WHERE other.doctoral_student_id = st.id AND other.definition_id = d.id
                                AND (other.status IN ('PASSED','REVIEWED')
                                  OR (other.event_id <> e.id AND other.status NOT IN ('DRAFT','WITHDRAWN','NOT_PASSED'))))
                  ) due ON true
                 WHERE u.id = ? AND u.active AND st.academic_status <> 'ENDED'
                 ORDER BY c.last_name, c.first_name, st.id, due.event_date, due.code
                """, rs -> {
            Student student = new Student(rs.getLong("id"), rs.getString("first_name") + " " + rs.getString("last_name"),
                    rs.getString("programme"), rs.getObject("current_semester", Short.class),
                    rs.getObject("current_study_year", Short.class), rs.getString("academic_status"));
            List<Notice> items = notices.computeIfAbsent(student, ignored -> new ArrayList<>());
            if (rs.getString("code") != null) {
                items.add(new Notice(rs.getLong("event_id"), rs.getString("code"), rs.getString("kind"),
                        rs.getString("academic_year"), rs.getTimestamp("event_date").toLocalDateTime(),
                        rs.getBoolean("published"),
                        rs.getObject("submission_id", Long.class), rs.getString("status")));
            }
        }, userId);
        return notices;
    }
}
