package mk.ukim.finki.phd.repository.activities;

import mk.ukim.finki.phd.model.activities.ActivityEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ActivityEventRepository extends JpaRepository<ActivityEvent, Long> {

    @Query("""
            select e from ActivityEvent e join fetch e.definition d join fetch d.studyProgram
            order by e.academicYear desc, d.semester, e.id
            """)
    List<ActivityEvent> findAllOrdered();

    @Query("""
            select e from ActivityEvent e join fetch e.definition d join fetch d.studyProgram
            where d.studyProgram.id = :programId and e.status = 'OPEN'
            order by d.semester
            """)
    List<ActivityEvent> findOpenForProgramme(@Param("programId") Long programId);

    @Query("""
            select e from ActivityEvent e join fetch e.definition d join fetch d.studyProgram
            left join fetch e.schoolRepresentative where e.id = :id
            """)
    Optional<ActivityEvent> findForDisplay(@Param("id") Long id);

    /** A42.5b: conferences whose agenda is published, held or archived, the newest first. */
    @Query("""
            select e from ActivityEvent e join fetch e.definition d join fetch d.studyProgram
            where d.kind = 'CONFERENCE' and e.status in ('PUBLISHED', 'HELD', 'ARCHIVED')
            order by e.heldOn desc nulls last, e.id desc
            """)
    List<ActivityEvent> findConferenceSessions();

    /**
     * V78's gate on a conference's → HELD / → ARCHIVED: the name of the gate that refuses
     * {@code toStatus} now, or NULL (always NULL for a seminar and for the other steps).
     */
    @Query(value = "SELECT conference_event_gate(:eventId, :toStatus)", nativeQuery = true)
    String gate(@Param("eventId") Long eventId, @Param("toStatus") String toStatus);

    /** Whether {@code role} organises events at all: it holds an edge of the event lifecycle (V59). */
    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM activity_event_allowed_transition t WHERE t.actor_role = :role)
            """, nativeQuery = true)
    boolean organises(@Param("role") String role);

    /** The statuses {@code role} may move this event to next: the edge rows, read as the guard reads them. */
    @Query(value = """
            SELECT t.to_status FROM activity_event_allowed_transition t
              JOIN activity_event e ON e.status = t.from_status
              JOIN activity_definition d ON d.id = e.definition_id
              JOIN activity_event_status s ON s.code = t.to_status
             WHERE e.id = :eventId AND t.actor_role = :role AND (t.kind IS NULL OR t.kind = d.kind)
             ORDER BY s.sort_order
            """, nativeQuery = true)
    List<String> nextStatuses(@Param("eventId") Long eventId, @Param("role") String role);
}
