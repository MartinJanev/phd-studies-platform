package mk.ukim.finki.phd.model.exceptions;

/**
 * The конкурс's рок за запишување has passed (Art. 30: the рокови "за другите елементи
 * поврзани со постапката за запишување ... се утврдуваат со Конкурсот"; spec §Управување со
 * конкурс lists "рокови за запишување" among the five). The database enforces it
 * (V17 {@code application_zenroll_window_tg}); this is the typed form so the web layer can
 * show a message instead of a constraint violation.
 */
public class EnrollmentWindowClosedException extends RuntimeException {
    public EnrollmentWindowClosedException() {
        super("the enrollment deadline for this конкурс has passed");
    }
}
