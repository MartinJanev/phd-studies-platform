package mk.ukim.finki.phd.model.exceptions;

/**
 * A signature on the договор cannot be withdrawn because the student is already enrolled.
 *
 * <p>Until запишување a signature is preparatory and may be withdrawn; Art. 32(1) ties the
 * договор's effect to запишување itself, and Art. 32 has no finality clause of the kind
 * Art. 28(3) gives an appeal decision. Afterwards the three signatures are the evidence
 * behind V6's {@code enforce_signed_contract_on_enroll}, which checks them only at the
 * moment of the transition — so removing one later would falsify it retroactively. The
 * database refuses it (V18 {@code scs_no_change_after_enrollment_tg}); this is the typed
 * form so the web layer can show a message instead of a constraint violation.
 */
public class EnrollmentAlreadyConfirmedException extends RuntimeException {
    public EnrollmentAlreadyConfirmedException() {
        super("the signatures are final once the student is enrolled");
    }
}
