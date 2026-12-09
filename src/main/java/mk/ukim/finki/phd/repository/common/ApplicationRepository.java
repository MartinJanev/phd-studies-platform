package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.Application;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ApplicationRepository extends JpaRepository<Application, Long> {

    Optional<Application> findByApplicationCode(String applicationCode);

    List<Application> findByCandidateId(Long candidateId);

    List<Application> findByCallStudyProgramIdAndStatus(Long callStudyProgramId, String status);

    /**
     * How many places a mentor has taken on one конкурс/programme. Pass the statuses V3
     * treats as occupying a slot, so this and the capacity trigger count the same thing.
     */
    long countByCallStudyProgramIdAndProposedMentorIdAndStatusIn(
            Long callStudyProgramId, Long proposedMentorId, Collection<String> statuses);

    /** Applications still in the procedure that propose this mentor (V47, Art. 46). */
    long countByCallStudyProgramIdAndProposedMentorIdAndStatusNotIn(
            Long callStudyProgramId, Long proposedMentorId, Collection<String> statuses);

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

    /** Submitted applications waiting for the administrative-office paperwork gate. */
    @Query("""
           SELECT a FROM Application a
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH a.candidate
           WHERE a.status = 'SUBMITTED'
           ORDER BY a.submittedAt DESC, a.id DESC
           """)
    List<Application> findSubmittedForAdministrativeReview();

    /**
     * Applications waiting for the academic gate (Art. 21/22; spec Фаза 3). Fetched deeply
     * enough for the queue screen to render after the transaction closes —
     * {@code open-in-view=false} makes anything left lazy a white-label error, not a slow page.
     */
    @Query("""
           SELECT a FROM Application a
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH a.candidate
           WHERE a.status = 'UNDER_ACADEMIC_REVIEW'
           ORDER BY a.submittedAt ASC, a.id ASC
           """)
    List<Application> findAwaitingAcademicReview();

    /** Candidatures anywhere on a конкурс — deleting one is refused while any exists. */
    @Query("SELECT count(a) FROM Application a WHERE a.callStudyProgram.call.id = :callId")
    long countByCallId(Long callId);

    /** Applications the academic gate has already ruled on, most recently decided first. */
    @Query("""
           SELECT a FROM Application a
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH a.candidate
           WHERE a.eligibilityOutcome IS NOT NULL
           ORDER BY a.eligibilityEvaluatedAt DESC, a.id DESC
           """)
    List<Application> findDecidedAtAcademicGate();

    /**
     * By programme and status, fetched deeply enough to render. The plain
     * findByCallStudyProgramIdAndStatus leaves the candidate lazy, which is fine for counting
     * and fatal for a screen — open-in-view is off.
     */
    @Query("""
           SELECT a FROM Application a
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH a.candidate
           WHERE a.callStudyProgram.id = :callStudyProgramId AND a.status = :status
           ORDER BY a.applicationCode
           """)
    List<Application> findByCallStudyProgramIdAndStatusForDisplay(Long callStudyProgramId, String status);
}
