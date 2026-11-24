package mk.ukim.finki.phd.model.enumerations;

/**
 * External English-proof status for U3 (Art. 21) — a certificate from the Faculty of
 * Philology or an international tester. Used only when English is not already proven by
 * a prior degree taught in English (which the evaluator derives on its own).
 */
public enum EnglishProofStatus {
    PROVEN,      // a valid B2 (or equivalent) proof has been verified
    NOT_PROVEN,  // reviewed and found insufficient
    UNVERIFIED   // not yet checked → U3 stays PENDING
}
