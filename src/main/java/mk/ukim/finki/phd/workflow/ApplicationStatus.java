package mk.ukim.finki.phd.workflow;

/**
 * The application status machine (CLAUDE.md). {@link #name()} matches a code in
 * {@code application_status} (V2). The legal edges are DATA in
 * {@code allowed_transition}, not encoded here — the database is the authority on which
 * moves are permitted, so this enum deliberately carries no transition table.
 */
public enum ApplicationStatus {
    DRAFT,
    SUBMITTED,
    UNDER_ADMINISTRATIVE_REVIEW,
    UNDER_ACADEMIC_REVIEW,
    ELIGIBLE,
    INELIGIBLE,
    RANKED,
    PRELIMINARY_ACCEPTED,
    PRELIMINARY_REJECTED,
    APPEAL_SUBMITTED,
    FINAL_ACCEPTED,
    FINAL_REJECTED,
    ENROLLED,
    WITHDRAWN
}
