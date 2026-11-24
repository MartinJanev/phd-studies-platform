package mk.ukim.finki.phd.model.enumerations;

/**
 * Structured reason for a negative outcome (invariant 5). Each constant's
 * {@link #name()} equals a code in {@code application_rejection_reason} (V2), so a
 * service can persist {@code reason.name()} straight into a {@code reason_code} column —
 * this enum mirrors that table in full.
 */
public enum RejectionReason {

    // --- eligibility conditions (produced by the U1–U5 evaluator) ---
    INSUFFICIENT_ECTS,             // U1
    INSUFFICIENT_GPA,              // U2
    NO_ENGLISH_PROOF,              // U3
    PRIOR_STUDIES_NOT_APPROPRIATE, // U4
    ADDITIONAL_CONDITIONS_UNMET,   // U5

    // --- workflow reasons (recorded on a status transition, not by the evaluator) ---
    INCOMPLETE_DOCUMENTS,          // administrative review found the documents incomplete
    NO_MENTOR_CAPACITY,            // no accredited mentor with a free slot (Art. 20(3))
    APPEAL_DISMISSED               // the council considered and dismissed the appeal
}
