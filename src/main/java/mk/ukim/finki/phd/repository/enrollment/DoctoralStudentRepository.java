package mk.ukim.finki.phd.repository.enrollment;

import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.List;

public interface DoctoralStudentRepository extends JpaRepository<DoctoralStudent, Long> {

    Optional<DoctoralStudent> findByApplicationId(Long applicationId);

    /** Application id and матичен број of every досие — the admin list marks those rows. */
    @Query("SELECT d.application.id, d.matriculationNumber FROM DoctoralStudent d")
    List<Object[]> findApplicationIdsAndMatriculationNumbers();

    @Query("""
           SELECT d FROM DoctoralStudent d
           JOIN FETCH d.application a
           JOIN FETCH a.candidate
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           WHERE a.candidate.id = :candidateId
           ORDER BY d.enrolledAt DESC
           """)
    List<DoctoralStudent> findForCandidate(Long candidateId);

    @Query("""
           SELECT d FROM DoctoralStudent d
           JOIN FETCH d.application a
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           JOIN FETCH a.candidate
           WHERE a.id = :applicationId
           """)
    Optional<DoctoralStudent> findByApplicationIdForDisplay(Long applicationId);
}
