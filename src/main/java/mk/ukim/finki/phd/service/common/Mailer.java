package mk.ukim.finki.phd.service.common;

/**
 * Sends one e-mail. The only way the application talks to a mail server (A42.8a).
 *
 * <p>DELIBERATELY AN INTERFACE, chosen by a property the way {@link DocumentStorage} is:
 *
 * <pre>
 *   phd.mail.transport=log     # default: nothing leaves the machine, one log line per mail
 *   phd.mail.transport=smtp    # real delivery through spring.mail.* (Mailpit locally, FINKI's relay later)
 * </pre>
 *
 * <p><b>Not called from a business transaction.</b> A service that wants to notify someone
 * writes a {@code notification_outbox} row in its own transaction (A42.8b/c); only the
 * dispatcher (A42.8d) calls {@link #send}, after that transaction has committed. So a
 * rolled-back status change sends nothing, and a mail-server outage never blocks one.
 *
 * <p>Privacy (E7): implementations never log a message body, and log the recipient masked.
 */
public interface Mailer {

    /**
     * Deliver the message, or throw {@link MailDeliveryException}. Returning normally means
     * the mail server accepted it, not that it reached the inbox.
     */
    void send(MailMessage message);
}
