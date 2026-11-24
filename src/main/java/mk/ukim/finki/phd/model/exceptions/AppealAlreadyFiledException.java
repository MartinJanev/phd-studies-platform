package mk.ukim.finki.phd.model.exceptions;

/**
 * A приговор has already been filed on this application. Art. 28 gives one appeal, and the
 * database enforces it ({@code appeal_application_uq}); this is the typed form so the web
 * layer can show a message.
 *
 * <p>The transition guard does <em>not</em> catch this case: V2 returns early when the new
 * status equals the old one, so moving an already-APPEAL_SUBMITTED application to
 * APPEAL_SUBMITTED is a silent no-op rather than an illegal edge.
 */
public class AppealAlreadyFiledException extends RuntimeException {
    public AppealAlreadyFiledException() {
        super("a приговор has already been filed on this application");
    }
}
