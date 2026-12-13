package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Mentor;
import mk.ukim.finki.phd.model.admission.MentorConsent;

import java.util.List;

/**
 * The mentor's two use cases from the specification: "Преглед на кандидати за менторство"
 * and "Давање согласност за менторство" (Art. 31) — plus the coordinator's side of the
 * relationship, accrediting mentors onto a конкурс with a slot count each.
 *
 * <p>Spec, "Управување со слободни места и ментори": the конкурс must be tied to a list of
 * accredited mentors with free places, <em>утврдена пред објавување на конкурсот</em>. That
 * "before publication" is a database rule (V15); the per-mentor place count ("број на места
 * по ментор") is what these methods maintain.
 */
public interface MentorService {

    /** Accredited mentors for one конкурс/programme, with how many places are taken. */
    List<AccreditedMentor> accreditedFor(Long callStudyProgramId);

    /** Active mentors not yet accredited for this конкурс/programme. */
    List<Mentor> availableToAccredit(Long callStudyProgramId);

    /**
     * Accredit a mentor for a programme or change their existing quota. The requested
     * {@code slots} and the places already taken are shared across the конкурс.
     */
    void accredit(Long callStudyProgramId, Long mentorId, int slots);

    /**
     * Withdraw an accreditation. Refused while any candidate is admitted under that mentor
     * for this programme: removing the row would leave an admitted candidate with no
     * accredited supervisor, which Art. 20(3) does not allow.
     */
    void withdrawAccreditation(Long callStudyProgramId, Long mentorId);

    /**
     * Art. 8: the Стручен совет confirms this programme's list of mentors. A конкурс is
     * published only once every programme's list is confirmed; a later change to a DRAFT's
     * list undoes it (V47).
     */
    void confirmMentorList(Long callStudyProgramId, String boardUsername);

    /** Candidates who proposed this mentor. */
    List<Application> candidatesFor(String mentorUsername);

    List<MentorConsent> consentsFor(String mentorUsername);

    /**
     * Record consent. {@code stage} is INITIAL (при конкурирање) or FINAL (по прием).
     * One of each per application — the database enforces it.
     */
    void recordConsent(Long applicationId, String mentorUsername, String stage, boolean granted, String note);

    /**
     * A mentor's accreditation on one конкурс/programme.
     *
     * @param slots "број на места по ментор" — how many candidates they may supervise in the конкурс
     * @param used  how many places are already taken across the конкурс, counting the statuses treated as
     *              occupying a slot ({@code PRELIMINARY_ACCEPTED}, {@code FINAL_ACCEPTED},
     *              {@code ENROLLED})
     */
    record AccreditedMentor(Long mentorId, String displayName, int slots, long used) {

        public long free() {
            return Math.max(0, slots - used);
        }
    }
}
