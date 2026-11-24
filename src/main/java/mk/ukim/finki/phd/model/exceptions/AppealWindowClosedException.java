package mk.ukim.finki.phd.model.exceptions;

/**
 * The конкурс's рок за приговор has passed (Art. 30; spec §Приговори: "во рок утврден со
 * конкурсот"). The database enforces it (V16 {@code appeal_window_tg}); this is the typed
 * form so the web layer can show a message instead of a constraint violation.
 */
public class AppealWindowClosedException extends RuntimeException {
    public AppealWindowClosedException() {
        super("the appeal deadline for this конкурс has passed");
    }
}
