package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.CallStudyProgram;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CallStudyProgramRepository extends JpaRepository<CallStudyProgram, Long> {

    List<CallStudyProgram> findByCallId(Long callId);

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
