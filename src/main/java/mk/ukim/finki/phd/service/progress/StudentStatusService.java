package mk.ukim.finki.phd.service.progress;

import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.enrollment.StudentDeadlineExtension;
import mk.ukim.finki.phd.model.enrollment.StudentHold;
import mk.ukim.finki.phd.model.enrollment.StudentStatusChange;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.HoldGround;
import mk.ukim.finki.phd.model.enumerations.StudentEndReason;

import java.time.LocalDate;
import java.util.List;

/**
 * The status of a doctoral student after enrollment (RC.15; Art. 76–79, 86): studying, on
 * hold (мирување), interrupted (прекин) or ended (престанок).
 *
 * <p>The status is on the досие, never on the application, and no change deletes anything.
 * PostgreSQL is the authority (V35): it decides which moves exist, insists on an actor, and
 * writes the history. This service turns the articles' conditions into messages first.
 *
 * <p>Nothing here happens by itself. Art. 76(2) and 79(1) describe conditions that arise on
 * their own. The recorded semester is not a calendar of re-enrolments, so a person
 * records each change. Failures are thrown with a message key.
 */
public interface StudentStatusService {

    /**
     * A student and the state of their Art. 76 clock.
     *
     * @param deadline       the рок of Art. 76(1): 6 years from the start of teaching of the
     *                       конкурс they enrolled under, plus the extensions of 76(3), plus
     *                       every day spent on hold (77(4)). While a мирување is running this
     *                       is the date as of today and moves a day later each day.
     * @param clockStopped   a мирување is running
     * @param deadlinePassed the рок has run out (never while the clock is stopped)
     */
    record Overview(DoctoralStudent student, LocalDate deadline, boolean clockStopped,
                    boolean deadlinePassed, int extensionMonths) {}

    record Detail(Overview overview, List<StudentHold> holds, List<StudentDeadlineExtension> extensions,
                  List<StudentStatusChange> history) {}

    /**
     * The students this actor may see, for the staff list. A role bound to a study programme
     * (V36 — today the координатор) gets the students of its own programmes; everyone else,
     * every student.
     */
    List<Overview> students(ActorRole role, String actorUser);

    /** The досиеја of the logged-in candidate — a person may have more than one over time. */
    List<Overview> forCandidate(String username);

    /**
     * One student. Like every changing method below, refused with
     * {@code AccessDeniedException} for an actor bound to other programmes.
     */
    Detail detail(Long studentId, ActorRole role, String actorUser);

    /** Record a confirmed semester or correct it with a reason. */
    void recordSemester(Long studentId, short semester, String note, ActorRole role, String actorUser);

    /** Art. 77: grant мирување. Needs a ground of 77(2) and the совет's decision (77(3)). */
    void putOnHold(Long studentId, HoldGround ground, String decisionRef, LocalDate startedOn,
                   ActorRole role, String actorUser);

    /**
     * Back to studying: reactivating a мирување (Art. 78(3)), which closes the period on
     * {@code on}, or continuing interrupted studies (Art. 79(3)), where {@code on} is unused.
     */
    void resume(Long studentId, LocalDate on, String note, ActorRole role, String actorUser);

    /** Art. 79(1): record that the studies were interrupted. */
    void interrupt(Long studentId, String note, ActorRole role, String actorUser);

    /**
     * Art. 86: end the status. Terminal. {@code DEADLINE_EXPIRED} only once the рок has run
     * out, {@code NOT_REACTIVATED} only from a мирување, {@code BY_LAW} only with a note.
     */
    void end(Long studentId, StudentEndReason reason, String note, ActorRole role, String actorUser);

    /** Art. 76(3): extend the рок, before it runs out, by at most 2 years in total. */
    void extendDeadline(Long studentId, int months, String decisionRef, ActorRole role, String actorUser);
}
