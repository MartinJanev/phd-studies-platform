package mk.ukim.finki.phd.repository.enrollment;

import mk.ukim.finki.phd.model.enrollment.StudentCourseEnrolment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface StudentCourseEnrolmentRepository
        extends JpaRepository<StudentCourseEnrolment, Long> {

    /**
     * A candidate's whole selection, course and teachers fetched — the screen shows
     * the Професор column for every row, so a lazy load per row would be N+1.
     */
    @Query("""
           SELECT e FROM StudentCourseEnrolment e
           JOIN FETCH e.course c
           WHERE e.application.id = :applicationId
           ORDER BY e.semester, c.code, c.name
           """)
    List<StudentCourseEnrolment> findForApplication(Long applicationId);

    Optional<StudentCourseEnrolment> findByApplicationIdAndCourseId(Long applicationId, Long courseId);

    long countByApplicationIdAndSemester(Long applicationId, Short semester);
}
