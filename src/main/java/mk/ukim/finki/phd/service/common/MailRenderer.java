package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.service.common.NotificationService.Notification;

/**
 * Turns an outbox row into the mail to send: subject and body from the template, the
 * parameters and the language. Called by the dispatcher (A42.8d) just before sending.
 */
public interface MailRenderer {

    /**
     * The message for {@code to}. Any exception counts as a failed attempt: it is recorded in
     * {@code last_error} (so its message must not quote the body) and the mail is retried.
     */
    MailMessage render(Notification notification, String to);
}
