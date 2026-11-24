package mk.ukim.finki.phd.model.exceptions;

/**
 * The совет has already ruled on this приговор. Art. 28(3) makes that ruling конечна, and
 * a V8 trigger refuses to change a recorded decision; this is the typed form so the web
 * layer can show a message.
 *
 * <p>Extends {@link IllegalStateException} so that every "already ruled" path — deciding
 * twice, or attaching evidence after the ruling — can share one type.
 */
public class AppealAlreadyDecidedException extends IllegalStateException {
    public AppealAlreadyDecidedException() {
        super("the совет has already ruled on this приговор (Art. 28(3))");
    }
}
