package mk.ukim.finki.phd.repository.admission;

import mk.ukim.finki.phd.model.admission.Appeal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface AppealRepository extends JpaRepository<Appeal, Long> {

    /** Optional, not List: {@code appeal_application_uq} allows one приговор per application. */
    Optional<Appeal> findByApplicationId(Long applicationId);

    /**
     * The совет's inbox: приговори nobody has ruled on, oldest first — Art. 28 gives the
     * candidate a рок, so the queue is worked in the order it arrived.
     *
     * <p>The fetches are not decoration: {@code open-in-view} is off, so a plain finder
     * renders in a test and then fails in the browser.
     */
    @Query("""
           SELECT a FROM Appeal a
           JOIN FETCH a.application app
           JOIN FETCH app.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           JOIN FETCH app.candidate
           WHERE a.decision IS NULL
           ORDER BY a.submittedAt
           """)
    List<Appeal> findAwaitingDecision();

    /** One приговор with everything the decide screen renders. */
    @Query("""
           SELECT a FROM Appeal a
           JOIN FETCH a.application app
           JOIN FETCH app.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           JOIN FETCH app.candidate
           WHERE a.id = :id
           """)
    Optional<Appeal> findByIdForDisplay(Long id);
}
