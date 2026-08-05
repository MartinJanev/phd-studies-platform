package mk.ukim.finki.phd.repository;

import mk.ukim.finki.phd.model.CallStudyProgram;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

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
}
