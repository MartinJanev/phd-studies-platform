package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.enumerations.ActivityKind;
import mk.ukim.finki.phd.service.common.NotificationService.Notification;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * The notifications slice 8 sends (A42.8e), one method per template in {@code templates/mail/}.
 * The method's arguments are exactly the parameters its template reads, so a caller cannot
 * forget one. Pass the result to {@code NotificationService.enqueue} in the transaction of the
 * status change.
 *
 * <p>Diagram A.1 asks for both. Which others are sent (changes requested, commission
 * appointed, …) is open question E5.
 */
public final class ActivityNotifications {

    public static final String EVENT_OPEN = "event-open";
    public static final String SUBMISSION_RETURNED = "submission-returned";
    public static final String DEADLINE_EXTENDED = "deadline-extended";

    /** The outbox's source types: the tables these notifications are about. */
    public static final String EVENT = "activity_event";
    public static final String SUBMISSION = "activity_submission";

    private ActivityNotifications() { }

    /**
     * Applications for an event are open until {@code deadline}, local time. For every student with
     * the obligation <em>and</em> their mentors (diagram A.1), in one call: the text addresses both.
     *
     * @param ordinal which of its kind: 1 for КОНФ-1
     */
    public static Notification eventOpen(long eventId, ActivityKind kind, int ordinal, String academicYear,
                                         LocalDateTime deadline) {
        return Notification.of(EVENT_OPEN, Map.of(
                        "kind", kind.name(),
                        "ordinal", String.valueOf(ordinal),
                        "academicYear", academicYear,
                        "deadline", deadline.toString()))
                .about(EVENT, eventId);
    }

    /**
     * The organiser extended an open event's deadline from {@code oldDeadline} to {@code newDeadline},
     * local time (V80). For everyone {@link #eventOpen} went to: the students and their mentors.
     */
    public static Notification deadlineExtended(long eventId, ActivityKind kind, int ordinal, String academicYear,
                                                LocalDateTime oldDeadline, LocalDateTime newDeadline) {
        return Notification.of(DEADLINE_EXTENDED, Map.of(
                        "kind", kind.name(),
                        "ordinal", String.valueOf(ordinal),
                        "academicYear", academicYear,
                        "oldDeadline", oldDeadline.toString(),
                        "newDeadline", newDeadline.toString()))
                .about(EVENT, eventId);
    }

    /** The coordinator returned the student's submission, with what has to be corrected. For the student. */
    public static Notification submissionReturned(long submissionId, ActivityKind kind, int ordinal,
                                                  String academicYear, String reason) {
        return Notification.of(SUBMISSION_RETURNED, Map.of(
                        "kind", kind.name(),
                        "ordinal", String.valueOf(ordinal),
                        "academicYear", academicYear,
                        "reason", reason))
                .about(SUBMISSION, submissionId);
    }
}
