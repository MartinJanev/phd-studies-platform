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
