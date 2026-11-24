package mk.ukim.finki.phd.model.exceptions;

/**
 * A конкурс cannot be deleted.
 *
 * <p>Two distinct reasons, kept apart because they call for different things from the user:
 * a published конкурс is a public act and is never deletable (Art. 20/30 — withdraw it by
 * changing its status, which is audited), whereas a draft that already has candidatures is
 * only blocked until those are dealt with.
 */
public class CallNotDeletableException extends RuntimeException {

    private final boolean published;

    private CallNotDeletableException(String message, boolean published) {
        super(message);
        this.published = published;
    }

    public static CallNotDeletableException alreadyPublished(String status) {
        return new CallNotDeletableException(
                "a конкурс at " + status + " has been published and cannot be deleted", true);
    }

    public static CallNotDeletableException hasApplications() {
        return new CallNotDeletableException(
                "this конкурс already has candidatures", false);
    }

    /** True when the конкурс is past DRAFT; false when it is a draft with candidatures. */
    public boolean isPublished() {
        return published;
    }
}
