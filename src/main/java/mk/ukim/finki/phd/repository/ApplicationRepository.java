package mk.ukim.finki.phd.repository;

import mk.ukim.finki.phd.model.Application;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ApplicationRepository extends JpaRepository<Application, Long> {

    Optional<Application> findByApplicationCode(String applicationCode);

    List<Application> findByCandidateId(Long candidateId);

    List<Application> findByCallStudyProgramIdAndStatus(Long callStudyProgramId, String status);

    /**
     * For screens: pulls in the programme and конкурс a template will display. The
     * associations are LAZY and {@code open-in-view} is off, so a plain finder would
     * render fine in a test and then fail in the browser.
     */
    @Query("""
           SELECT a FROM Application a
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           WHERE a.candidate.id = :candidateId
           ORDER BY a.id DESC
           """)
    List<Application> findByCandidateIdForDisplay(Long candidateId);

    @Query("""
           SELECT a FROM Application a
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           JOIN FETCH a.candidate
           WHERE a.id = :id
           """)
    Optional<Application> findByIdForDisplay(Long id);

    /** Applications that proposed a given mentor — the mentor's own queue. */
    @Query("""
           SELECT a FROM Application a
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH a.candidate
           WHERE a.proposedMentorId = :mentorId
           ORDER BY a.id DESC
           """)
    List<Application> findByProposedMentor(Long mentorId);

    /** Every application, for the administration screen. */
    @Query("""
           SELECT a FROM Application a
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH a.candidate
           ORDER BY a.id DESC
           """)
    List<Application> findAllForDisplay();
}
