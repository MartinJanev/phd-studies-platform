package mk.ukim.finki.phd.model.exceptions;

/**
 * A candidate already has an application for this programme in this конкурс. The database
 * enforces it (V1 UNIQUE); this is the typed form so the web layer can show a message.
 */
public class DuplicateApplicationException extends RuntimeException {
    public DuplicateApplicationException() {
        super("an application for this study programme already exists");
    }
}
