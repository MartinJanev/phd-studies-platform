package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.activities.ActivityEvent;
import mk.ukim.finki.phd.model.activities.ConferenceOutcomeChange;
import mk.ukim.finki.phd.model.enumerations.ActivitySubmissionStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * A42.5b and A42.5c: the conference session of diagram A.2 and its записник.
 *
 * <p>The session walks the agenda; for each candidate a member of their approved commission
 * records ОСВОЕНИ / НЕОСВОЕНИ ЕКТС and the three members sign; once every candidate has an
 * outcome the organiser marks the event HELD. Who may record and sign is not decided here: it is
 * the member_only edges of {@code activity_submission_allowed_transition} and the commission
 * membership, asked through V78's {@code conference_outcome_refusal}, which the guards also use.
 *
 * <p>Who sees what. An organiser (a role holding event-lifecycle edges, V59) sees the sessions
 * of its programmes (V36). A commission member sees the sessions where they sit, and the outcome
 * and signatures only of the candidates whose commission they are on; the agenda itself is public
 * (A42.1f). The student sees their own записник.
 */
public interface ConferenceSessionService {

    /** The published, held and archived conferences this actor may open. */
    List<SessionRow> sessions(ActorRole role, String actorUser);

    Session session(Long eventId, ActorRole role, String actorUser);

    /**
     * Record the outcome, or change it (or its note); a change clears the signatures (V78).
     * {@code expectedVersion} is the version the member read: null when none was recorded yet. A
     * record changed since then is refused ({@code session.error.stale}), never overwritten.
     */
    void record(Long eventId, Long submissionId, ActivitySubmissionStatus outcome, String note,
                Integer expectedVersion, ActorRole role, String actorUser);

    /**
     * Sign the version of the record the member read; the third signature makes it final. A
     * record changed since then is refused ({@code session.error.stale}).
     */
    void sign(Long eventId, Long submissionId, int expectedVersion, ActorRole role, String actorUser);

    /** Diagram A.2 „уште кандидати? не“: the agenda is done, the event is HELD (V78 gate). */
    void markHeld(Long eventId, ActorRole role, String actorUser);

    /**
     * A42.5c: the записник of one candidate, for an organiser or a member, or — once all three
     * have signed — the student themselves, without the internal history.
     */
    Minutes minutes(Long submissionId, ActorRole role, String actorUser);

    record SessionRow(Long eventId, String activityCode, String academicYear,
                      Instant heldOn, String venue, String status) {}

    record Session(ActivityEvent event, boolean open, boolean organiser, List<AgendaItem> agenda,
                   boolean mayMarkHeld, boolean agendaDone) {}

    /**
     * One candidate on the agenda. {@code detailVisible} is false for a viewer who is neither an
     * organiser nor on this candidate's commission: they see the agenda line only. {@code position}
     * is null for an accepted candidate the intake gave no place: listed last, still evaluated.
     * {@code version} is the record's version, which the record and sign forms post back.
     */
    record AgendaItem(Long submissionId, Short position, String studentName, String title, String status,
                      boolean detailVisible, boolean commissionApproved, List<Signer> members,
                      String outcome, String note, String recordedBy, String recordedRole, Instant recordedAt,
                      Integer version, List<String> recordable, boolean maySign) {

        public boolean finalised() {
            return "PASSED".equals(status) || "NOT_PASSED".equals(status);
        }
    }

    /**
     * A member's seat (MENTOR, SCHOOL, HEAD or null) and signature on the current outcome. For a
     * member who has signed, name, role and seat are the ones recorded on the signature (V78);
     * for the others, the current ones.
     */
    record Signer(Long userId, String fullName, String role, String seat, Instant signedAt) {
        public boolean signed() {
            return signedAt != null;
        }
    }

    /** {@code programme}: the student's study programme. */
    record Minutes(Long submissionId, String programme, String activityCode, Short ordinal, Short semester,
                   BigDecimal ects, String academicYear, Instant heldOn, String venue,
                   String studentName, String matriculationNumber, String title, Short position,
                   String outcome, String note, String recordedBy, Instant recordedAt,
                   List<Signer> members, boolean finalised, Instant finalisedAt,
                   boolean audit, List<ConferenceOutcomeChange> history) {

        public boolean recorded() {
            return outcome != null;
        }
    }
}
