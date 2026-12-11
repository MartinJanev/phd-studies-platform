package mk.ukim.finki.phd.service.common.impl;

import mk.ukim.finki.phd.service.common.MailMessage;
import mk.ukim.finki.phd.service.common.Mailer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * The default {@link Mailer}: sends nothing and writes one log line per mail. Used in
 * development without Mailpit, in the tests, and anywhere no SMTP relay is configured yet,
 * so the rest of the notification chain (outbox, dispatcher) works without a mail server.
 *
 * <p>Logs the masked recipient and the subject, never the body (E7).
 */
@Service
@ConditionalOnProperty(name = "phd.mail.transport", havingValue = "log", matchIfMissing = true)
public class LoggingMailer implements Mailer {

    private static final Logger log = LoggerFactory.getLogger(LoggingMailer.class);

    @Override
    public void send(MailMessage message) {
        log.info("mail not sent (phd.mail.transport=log): to={} subject=\"{}\"",
                message.maskedRecipient(), message.subject());
    }
}
