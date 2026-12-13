package mk.ukim.finki.phd.service.common;

/**
 * A mail could not be handed to the mail server. The dispatcher (A42.8d) records the message
 * in {@code notification_outbox.last_error} and retries; it is never shown to a user.
 */
public class MailDeliveryException extends RuntimeException {

    public MailDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
