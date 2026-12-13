package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.CallStudyProgram;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CallStudyProgramRepository extends JpaRepository<CallStudyProgram, Long> {

    List<CallStudyProgram> findByCallId(Long callId);

    /** Hold the call's shared capacity lock until the surrounding transaction ends. */
    @Query(value = "SELECT lock_call_admission_capacity(:callStudyProgramId)", nativeQuery = true)
    Long lockAdmissionCapacity(Long callStudyProgramId);

    /** Art. 8 (V47): the Стручен совет confirms this programme's list of mentors. */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
           UPDATE CallStudyProgram csp
              SET csp.mentorListConfirmedAt = :at, csp.mentorListConfirmedBy = :by
            WHERE csp.id = :id
           """)
    int confirmMentorList(Long id, Instant at, String by);

    /**
     * Programmes of this конкурс whose mentors the Стручен совет has not yet confirmed (Art. 8).
     * One without any mentor is left out: V15 refuses that publication with its own reason.
     */
    @Query("""
           SELECT count(csp) FROM CallStudyProgram csp
            WHERE csp.call.id = :callId AND csp.mentorListConfirmedAt IS NULL
              AND EXISTS (SELECT 1 FROM CallStudyProgramMentor m WHERE m.callStudyProgramId = csp.id)
           """)
    long countUnconfirmedMentorLists(Long callId);

    Optional<CallStudyProgram> findByCallIdAndStudyProgramId(Long callId, Long studyProgramId);

    /**
     * For screens. The associations are LAZY and {@code open-in-view} is off, so anything
     * a template touches must be fetched here — otherwise rendering fails with
     * LazyInitializationException once the transaction has closed.
     */
    @Query("""
           SELECT csp FROM CallStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           ORDER BY csp.id
           """)
    List<CallStudyProgram> findAllForDisplay();

    /**
     * The programmes a candidate may actually apply to: on a конкурс that is PUBLISHED or
     * ACTIVE (the two statuses V1's submission trigger accepts) and whose рок за
     * пријавување has not passed (Art. 30).
     *
     * <p>Without this filter every screen offered every programme ever configured, and the
     * candidate only learned the конкурс was a draft or long closed when submission was
     * refused — after filling in the whole application.
     */
    @Query("""
           SELECT csp FROM CallStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call c
           WHERE c.status IN ('PUBLISHED', 'ACTIVE')
             AND c.submissionDeadline > :now
           ORDER BY c.academicYear DESC, csp.studyProgram.name
           """)
    List<CallStudyProgram> findOpenForDisplay(Instant now);

    /** One programme, with its конкурс and programme fetched — same reason as above. */
    @Query("""
           SELECT csp FROM CallStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           WHERE csp.id = :id
           """)
    Optional<CallStudyProgram> findByIdForDisplay(Long id);
}
