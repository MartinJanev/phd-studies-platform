package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.AppUserStudyProgram;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallCorrection;
import mk.ukim.finki.phd.model.common.CallStatusChange;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;

import java.util.List;
import java.util.Map;

/**
 * Administration and demo tooling: see every application, correct one, delete one, or
 * force it to any status.
 *
 * <p>Forcing a status still goes through the guarded transition service as
 * {@code SYSTEM_ADMIN}, so it is recorded in the audit trail like any other change —
 * an override is always visible as an override, never invisible.
 */
public interface AdminService {

    List<Application> allApplications();

    /** Correct the free-text fields of an application. Does not touch status. */
    void editApplication(Long applicationId, String researchInterest);

    /** Delete an application and everything hanging off it. */
    void deleteApplication(Long applicationId);

    // ---- конкурси (TX.6) ---------------------------------------------------

    List<Call> allCalls();

    /**
     * Correct the text of a конкурс — its назив in both languages and the three free-text
     * Art. 20(5) elements — whatever its status. This is the fix for a typo in a конкурс that
     * has already been published, which the coordinator's own screen rightly refuses.
     *
     * <p>It is an override, so it is recorded: one {@code call_correction} row per field that
     * actually changed, keeping the superseded text and naming {@code actorUser}. A call that
     * changes nothing writes nothing.
     *
     * <p>What it deliberately cannot do: touch the рокови, the academic year or the status.
     * The рокови are frozen at publication for everyone (V33), and whether a published
     * конкурс may be amended in substance is open question #3. The database still judges the
     * result — a published конкурс cannot lose its критериуми за селекција (V15).
     */
    void correctCall(Long callId, CallText text, String actorUser);

    /** Every recorded correction, newest first. */
    List<CallCorrection> callCorrections();

    /**
     * Take a конкурс one lifecycle step back — {@code ARCHIVED → CLOSED} or
     * {@code CLOSED → ACTIVE} — with a required reason, recorded with {@code actorUser} in
     * {@code call_status_change} (V51, TX.11). Nothing returns to {@code PUBLISHED} or
     * {@code DRAFT}. Delegates to {@link CallService#stepBack}, which owns the lifecycle.
     */
    void stepCallBack(Long callId, String actorUser, String reason);

    /** Where a step back from {@code currentStatus} would lead, or null when none is allowed. */
    String callStepBackTarget(String currentStatus);

    /** Every lifecycle step of every конкурс, forward and back, newest first. */
    List<CallStatusChange> callStatusChanges();

    /**
     * The correctable text of a конкурс, in both languages (Art. 20(1), TX.19).
     *
     * <p>From publication every text filled in Macedonian needs its English version (V50/V52), so
     * a correction that fills one without the other on a published конкурс is refused.
     *
     * @param nameEn              blank means "same as the назив", as on creation
     * @param selectionCriteria   blank clears it — legal only while the конкурс is DRAFT
     * @param otherElements       blank clears it
     * @param organizerUnitEn     English versions: blank clears, null leaves the stored text as it is
     * @param selectionCriteriaEn see {@code organizerUnitEn}
     * @param otherElementsEn     see {@code organizerUnitEn}
     */
    record CallText(String name, String nameEn, String organizerUnit, String selectionCriteria,
                    String otherElements, String organizerUnitEn, String selectionCriteriaEn,
                    String otherElementsEn) {

        /** The Macedonian texts and the назив only; every other English text is left as stored. */
        public CallText(String name, String nameEn, String organizerUnit, String selectionCriteria,
                        String otherElements) {
            this(name, nameEn, organizerUnit, selectionCriteria, otherElements, null, null, null);
        }
    }

    /**
     * Force any status, including backwards — e.g. to re-run a demo.
     *
     * <p>It moves the status and nothing written beside it, so it refuses the moves that
     * would leave the two disagreeing (V34, V38 — TX.8, TX.10), each with a message key:
     * <ul>
     *   <li>out of {@code ENROLLED} while there is a студентско досие — that is
     *       {@link #undoEnrollment}, which is explicit about what it destroys;</li>
     *   <li>to {@code ENROLLED} without one — enrolling is the candidate's act and opens it;</li>
     *   <li>back to or before the academic gate while the совет's decision is recorded —
     *       that is {@link #reopenAcademicReview};</li>
     *   <li>to {@code ELIGIBLE}, {@code RANKED} or {@code INELIGIBLE} against, or without,
     *       the decision the совет recorded.</li>
     * </ul>
     */
    void forceStatus(Long applicationId, ApplicationStatus toStatus, String actorUser, String note);

    // ---- запишување (TX.8) -------------------------------------------------

    /** Application id → матичен број, for every application that has a студентско досие. */
    Map<Long, String> matriculationNumbers();

    /**
     * Undo an enrollment that should not have happened: remove the студентско досие and move
     * the application back to {@code FINAL_ACCEPTED}, together or not at all.
     *
     * <p>This is the only code path that removes a досие, and {@code /admin/**} is
     * {@code SYSTEM_ADMIN}-only. The договор and its three signatures are kept, so the
     * candidate can be enrolled again while the рок за запишување is still open.
     *
     * <p>The матичен број does not survive as a row, so it is written — with the reason,
     * which is required — into the audit note of the transition, as {@code actorUser}.
     *
     * <p>Refused when the student already has годишни извештаи: they hang off the досие and
     * would be deleted with it, and a student who has reported on a year of study was not
     * enrolled by mistake. Leaving the studies is a status of the student (RC.15), not this.
     */
    void undoEnrollment(Long applicationId, String actorUser, String reason);

    /**
     * Withdraw the совет's decision at the academic gate (TX.10): the application returns to
     * {@code UNDER_ACADEMIC_REVIEW} and its eligibility outcome is cleared, in one
     * transaction — so it is in the совет's queue and no longer in its decided list, never
     * both and never neither.
     *
     * <p>The only code path that clears a recorded outcome (V38 refuses any other). The
     * withdrawn outcome, who recorded it and the reason — required — go into the audit note
     * of the transition, as {@code actorUser}. The per-condition results are kept: they are
     * the working assessment, and the совет decides again from them.
     *
     * <p>Every other guard still applies, so an application on a published list or with a
     * досие is refused where those rules refuse it.
     */
    void reopenAcademicReview(Long applicationId, String actorUser, String reason);

    // ---- координатори и студиски програми (TX.9) ---------------------------

    /**
     * Every account whose role is bound to a study programme (V36 — today the координатор),
     * with the programmes assigned to it. An account with none can act on nothing, so it is
     * listed all the same: that is the state an administrator needs to see.
     */
    List<ProgrammeAssignments> programmeAssignments();

    List<StudyProgram> allStudyProgrammes();

    /**
     * Bind an account to a study programme, recording {@code actorUser} as who granted it.
     * Assigning what is already assigned changes nothing. The database refuses an account
     * whose role is not programme-scoped (V36).
     */
    void assignProgramme(Long appUserId, Long studyProgramId, String actorUser);

    /** Take a programme away. From that moment the account can no longer act on it. */
    void unassignProgramme(Long appUserId, Long studyProgramId);

    record ProgrammeAssignments(AppUser user, List<AppUserStudyProgram> assignments) {

        public boolean has(Long studyProgramId) {
            return assignments.stream().anyMatch(a -> a.getStudyProgram().getId().equals(studyProgramId));
        }
    }
}
