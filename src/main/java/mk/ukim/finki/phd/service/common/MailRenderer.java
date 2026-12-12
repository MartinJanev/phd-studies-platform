package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.service.common.NotificationService.Notification;

/**
 * Turns an outbox row into the mail to send: subject and body from the template, the
 * parameters and the language. Called by the dispatcher (A42.8d) just before sending.
 *
 * <p><b>No implementation yet.</b> The templates and their subjects are A42.8e. Until a bean
 * implements this, the dispatcher sends nothing and every row stays PENDING.
 */
public interface MailRenderer {

    /**
     * The message for {@code to}. Any exception counts as a failed attempt: it is recorded in
     * {@code last_error} (so its message must not quote the body) and the mail is retried.
     */
    MailMessage render(Notification notification, String to);
}
