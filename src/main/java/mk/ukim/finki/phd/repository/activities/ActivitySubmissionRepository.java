package mk.ukim.finki.phd.repository.activities;

import mk.ukim.finki.phd.model.activities.ActivitySubmission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ActivitySubmissionRepository extends JpaRepository<ActivitySubmission, Long> {

    @Query("""
            select s from ActivitySubmission s join fetch s.event e join fetch e.definition d
            where s.student.id = :studentId order by d.semester, s.id
            """)
    List<ActivitySubmission> findForStudent(@Param("studentId") Long studentId);

    @Query("""
            select s from ActivitySubmission s join fetch s.student st join fetch st.application a
            join fetch a.candidate where s.event.id = :eventId and s.status <> 'DRAFT'
            order by s.agendaPosition nulls last, s.id
            """)
    List<ActivitySubmission> findForIntake(@Param("eventId") Long eventId);

    @Query("""
            select s from ActivitySubmission s join fetch s.event e join fetch e.definition d join fetch d.studyProgram
            join fetch s.student st join fetch st.application a join fetch a.candidate
            where s.id = :id
            """)
    Optional<ActivitySubmission> findForDisplay(@Param("id") Long id);

    /** A42.3e: the submissions that have, or need, a commission — accepted or further along. */
    @Query("""
            select s from ActivitySubmission s join fetch s.event e join fetch e.definition d join fetch d.studyProgram
            join fetch s.student st join fetch st.application a join fetch a.candidate
            where s.status in ('ACCEPTED', 'UNDER_REVIEW', 'CHANGES_REQUESTED', 'REVIEWED', 'PASSED', 'NOT_PASSED')
            order by e.academicYear desc, d.semester, a.candidate.lastName, s.id
            """)
    List<ActivitySubmission> findForCommissions();

    @Query("select s.id from ActivitySubmission s where s.event.id = :eventId")
    List<Long> findIdsByEvent(@Param("eventId") Long eventId);

    /** The statuses {@code role} may move this submission to next: the edge rows, read as the guard reads them. */
    @Query(value = """
            SELECT t.to_status FROM activity_submission_allowed_transition t
              JOIN activity_submission s ON s.status = t.from_status
              JOIN activity_event e ON e.id = s.event_id
              JOIN activity_definition d ON d.id = e.definition_id
              JOIN activity_submission_status st ON st.code = t.to_status
             WHERE s.id = :id AND t.actor_role = :role AND (t.kind IS NULL OR t.kind = d.kind)
               AND NOT t.member_only
             ORDER BY st.sort_order
            """, nativeQuery = true)
    List<String> nextStatuses(@Param("id") Long submissionId, @Param("role") String role);

    @Query(value = """
            SELECT max(agenda_position) FROM activity_submission WHERE event_id = :eventId
            """, nativeQuery = true)
    Short maxAgendaPosition(@Param("eventId") Long eventId);
}
