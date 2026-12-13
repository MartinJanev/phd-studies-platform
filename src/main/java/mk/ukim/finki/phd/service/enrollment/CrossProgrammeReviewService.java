package mk.ukim.finki.phd.service.enrollment;

import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.enrollment.CrossProgrammeReview;
import mk.ukim.finki.phd.model.enrollment.CrossProgrammeReview.Outcome;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.enrollment.CrossProgrammeReviewRepository.OpenCase;

import java.math.BigDecimal;
import java.util.List;

/**
 * T6.8 — the совет looks at a selection with subjects from another study programme and records
 * whether their contents overlap with the rest, and what it does about it (elaborate, p.18,
 * rule 4). It is an obligation of the совет, not a condition: nothing waits for it.
 *
 * <p>Reads and writes are limited to the programmes the actor may act on (V36).
 */
public interface CrossProgrammeReviewService {

    /** The selections no review covers yet, the ones the mentor has begun signing first. */
    List<OpenCase> awaiting(ActorRole role, String username);

    /** Every recorded review, newest first. */
    List<CrossProgrammeReview> reviewed(ActorRole role, String username);

    /** One candidate's electives, and the reviews there have been of them. */
    Detail detail(Long applicationId, ActorRole role, String username);

    /**
     * Record the совет's finding.
     *
     * @param note          the measures; required for {@link Outcome#MEASURES}
     * @param seenCourseIds the electives that were on the reviewer's screen. If the mentor has
     *                      changed the selection since, the review is refused: it would be of
     *                      subjects nobody looked at.
     */
    void record(Long applicationId, Outcome outcome, String note, List<Long> seenCourseIds,
                ActorRole role, String username);

    /**
     * @param open      whether the совет still has to review the selection as it is now
     * @param electives the subjects from another programme first; the mandatory ones left out
     */
    record Detail(Application application, boolean open, List<Elective> electives,
                  List<CrossProgrammeReview> reviews) {
    }

    record Elective(Long courseId, String name, String scienceArea, Short semester, BigDecimal ects,
                    List<String> teachers, boolean fromOtherProgramme, boolean signed) {
    }
}
