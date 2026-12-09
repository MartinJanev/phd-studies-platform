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

    /** The students admitted under a mentor (application.proposed_mentor_id, V3) — Art. 47(1)'s "студентот". */
    @Query("""
           SELECT d FROM DoctoralStudent d
           JOIN FETCH d.application a
           JOIN FETCH a.candidate c
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           WHERE a.proposedMentorId = :mentorId
           ORDER BY c.lastName, c.firstName, d.id
           """)
    List<DoctoralStudent> findForMentor(Long mentorId);

    /** Every student, with what the staff list shows (open-in-view is off). */
    @Query("""
           SELECT d FROM DoctoralStudent d
           JOIN FETCH d.application a
           JOIN FETCH a.candidate c
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           ORDER BY c.lastName, c.firstName, d.id
           """)
    List<DoctoralStudent> findAllForDisplay();

    @Query("""
           SELECT d FROM DoctoralStudent d
           JOIN FETCH d.application a
           JOIN FETCH a.candidate
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           WHERE d.id = :id
           """)
    Optional<DoctoralStudent> findByIdForDisplay(Long id);
}
