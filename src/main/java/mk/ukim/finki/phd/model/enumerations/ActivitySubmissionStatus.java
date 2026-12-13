package mk.ukim.finki.phd.model.enumerations;

/**
 * Statuses of an Art. 42 submission (V60), as the team confirmed them. Which moves are legal,
 * and for whom, is the database's {@code activity_submission_allowed_transition}.
 */
public enum ActivitySubmissionStatus {
    DRAFT,
    SUBMITTED,
    RETURNED,
    ACCEPTED,
    UNDER_REVIEW,
    CHANGES_REQUESTED,
    REVIEWED,
    PASSED,
    NOT_PASSED,
    WITHDRAWN
}
