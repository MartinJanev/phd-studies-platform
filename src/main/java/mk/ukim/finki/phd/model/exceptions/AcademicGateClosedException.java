package mk.ukim.finki.phd.model.exceptions;

/**
 * The application is no longer at the academic gate, so its conditions cannot be decided
 * again.
 *
 * <p>This is not merely a UI nicety. {@code evaluateAndRecord} <em>overwrites</em> the stored
 * per-condition results, and the status guard would not stop it: V2 returns early when the
 * new status equals the old, so re-deciding an already-{@code ELIGIBLE} application would
 * silently rewrite the record of what the совет decided and report success. The recorded
 * decision is a legal act under Art. 27(1); it is read afterwards, not re-made.
 *
 * <p>Correcting a decision therefore goes the audited way — the {@code SYSTEM_ADMIN} override
 * returns the application to {@code UNDER_ACADEMIC_REVIEW}, which is recorded in
 * {@code application_status_change} with an actor, rather than a quiet second save.
 */
public class AcademicGateClosedException extends RuntimeException {
    public AcademicGateClosedException(String status) {
        super("the application is at " + status + ", no longer at the academic gate");
    }
}
