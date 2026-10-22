package mk.ukim.finki.phd.model.exceptions;

/**
 * Thrown when the database rejects a status transition — an illegal from→to edge, a role
 * not permitted to make it, or a missing structured reason. The guard lives in the
 * database (V2); this is the typed wrapper the web layer can present to a user.
 */
public class TransitionNotAllowedException extends RuntimeException {

    public TransitionNotAllowedException(String message, Throwable cause) {
        super(message, cause);
    }
}
