package mk.ukim.finki.phd.repository.progress;

import mk.ukim.finki.phd.model.progress.DoctoralAnnualReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DoctoralAnnualReportRepository extends JpaRepository<DoctoralAnnualReport, Long> {

    Optional<DoctoralAnnualReport> findByStudentIdAndAcademicYear(Long studentId, String academicYear);

    boolean existsByStudentId(Long studentId);

    @Query("""
           SELECT r FROM DoctoralAnnualReport r
           JOIN FETCH r.student s
           JOIN FETCH s.application a
           JOIN FETCH a.candidate
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           WHERE a.candidate.id = :candidateId
           ORDER BY r.academicYear DESC
           """)
    List<DoctoralAnnualReport> findForCandidate(Long candidateId);

    @Query("""
           SELECT r FROM DoctoralAnnualReport r
           JOIN FETCH r.student s
           JOIN FETCH s.application a
           JOIN FETCH a.candidate
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           WHERE a.proposedMentorId = :mentorId
             AND r.status <> 'DRAFT'
           ORDER BY r.academicYear DESC, a.candidate.lastName, a.candidate.firstName
           """)
    List<DoctoralAnnualReport> findForMentor(Long mentorId);

    @Query("""
           SELECT r FROM DoctoralAnnualReport r
           JOIN FETCH r.student s
           JOIN FETCH s.application a
           JOIN FETCH a.candidate
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           ORDER BY r.academicYear DESC, a.candidate.lastName, a.candidate.firstName
           """)
    List<DoctoralAnnualReport> findAllForDisplay();

    @Query("""
           SELECT r FROM DoctoralAnnualReport r
           JOIN FETCH r.student s
           JOIN FETCH s.application a
           JOIN FETCH a.candidate
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           WHERE r.id = :id
           """)
    Optional<DoctoralAnnualReport> findForDisplay(Long id);

    /** Where {@code role} may move this report next: the edge rows, read as V74's guard reads them. */
    @Query(value = """
            SELECT t.to_status FROM annual_report_allowed_transition t
              JOIN doctoral_annual_report r ON r.status = t.from_status
              JOIN annual_report_status st ON st.code = t.to_status
             WHERE r.id = :id AND t.actor_role = :role
             ORDER BY st.sort_order
            """, nativeQuery = true)
    List<String> nextStatuses(@Param("id") Long reportId, @Param("role") String role);
}
