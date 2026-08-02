package mk.ukim.finki.phd.eligibility;

/**
 * Structured reason a condition was NOT met (invariant 5). Each constant's
 * {@link #name()} equals a code in {@code application_rejection_reason} (V2), so a
 * service can persist {@code reason.name()} straight into {@code reason_code}.
 */
public enum RejectionReason {
    INSUFFICIENT_ECTS,             // U1
    INSUFFICIENT_GPA,              // U2
    NO_ENGLISH_PROOF,              // U3
    PRIOR_STUDIES_NOT_APPROPRIATE, // U4
    ADDITIONAL_CONDITIONS_UNMET    // U5
}
