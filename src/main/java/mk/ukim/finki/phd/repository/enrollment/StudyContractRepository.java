package mk.ukim.finki.phd.repository.enrollment;

import mk.ukim.finki.phd.model.enrollment.StudyContract;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface StudyContractRepository extends JpaRepository<StudyContract, Long> {

    Optional<StudyContract> findByApplicationId(Long applicationId);

    @Query("""
           SELECT c FROM StudyContract c
           JOIN FETCH c.application a
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           JOIN FETCH a.candidate
           WHERE a.id = :applicationId
           """)
    Optional<StudyContract> findByApplicationIdForDisplay(Long applicationId);

    /**
     * Contracts whose application is in {@code status}, with the graph the list screen walks
     * already fetched. {@code open-in-view=false} means anything left lazy here throws
     * LazyInitializationException at render time, not at query time.
     */
    @Query("""
           SELECT c FROM StudyContract c
           JOIN FETCH c.application a
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           JOIN FETCH a.candidate
           WHERE a.status = :status
           ORDER BY c.generatedAt
           """)
    List<StudyContract> findForDisplayByApplicationStatus(String status);

    /** Which of these applications already have a contract — one statement, for the list screen. */
    @Query("SELECT c.application.id FROM StudyContract c WHERE c.application.id IN :applicationIds")
    List<Long> findApplicationIdsWithContract(Collection<Long> applicationIds);
}
