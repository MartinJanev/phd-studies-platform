package mk.ukim.finki.phd.repository.enrollment;

import mk.ukim.finki.phd.model.enrollment.SubjectChangeRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SubjectChangeRequestRepository extends JpaRepository<SubjectChangeRequest, Long> {

    @Query("""
            select distinct r from SubjectChangeRequest r left join fetch r.items i left join fetch i.course
            where r.application.id = :applicationId order by r.submittedAt desc
            """)
    List<SubjectChangeRequest> findForApplication(@Param("applicationId") Long applicationId);

    @Query("""
            select r from SubjectChangeRequest r join fetch r.application a join fetch a.candidate
            join fetch a.callStudyProgram csp join fetch csp.studyProgram
            where (:decided = false and r.decision is null) or (:decided = true and r.decision is not null)
            order by r.submittedAt
            """)
    List<SubjectChangeRequest> findByDecided(@Param("decided") boolean decided);

    @Query("""
            select distinct r from SubjectChangeRequest r join fetch r.application a join fetch a.candidate
            join fetch a.callStudyProgram csp join fetch csp.studyProgram
            left join fetch r.items i left join fetch i.course where r.id = :id
            """)
    Optional<SubjectChangeRequest> findForDisplay(@Param("id") Long id);

    @Query(value = "SELECT subject_selection_frozen(:applicationId)", nativeQuery = true)
    boolean selectionFrozen(@Param("applicationId") Long applicationId);
}
