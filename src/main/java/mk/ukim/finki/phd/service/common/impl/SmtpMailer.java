package mk.ukim.finki.phd.service.common.impl;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import mk.ukim.finki.phd.config.MailSettings;
import mk.ukim.finki.phd.service.common.MailDeliveryException;
import mk.ukim.finki.phd.service.common.MailMessage;
import mk.ukim.finki.phd.service.common.Mailer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;

/**
 * Real delivery through Spring's {@link JavaMailSender}, configured by {@code spring.mail.*}.
 * Locally that is Mailpit ({@code application-mailpit.properties}) or your own Gmail
 * ({@code application-gmail.properties}); in production, FINKI's relay once open question E6 is settled.
 *
 * <p>Fails at startup, not at the first mail, when {@code phd.mail.from} or
 * {@code spring.mail.host} is missing: a misconfigured server should not look healthy.
 */
@Service
@ConditionalOnProperty(name = "phd.mail.transport", havingValue = "smtp")
public class SmtpMailer implements Mailer {

    private static final Logger log = LoggerFactory.getLogger(SmtpMailer.class);

    private final JavaMailSender sender;
    private final MailSettings settings;

    public SmtpMailer(org.springframework.beans.factory.ObjectProvider<JavaMailSender> sender,
                      MailSettings settings) {
        this.sender = sender.getIfAvailable();
        if (this.sender == null) {
            throw new IllegalStateException(
                    "phd.mail.transport=smtp needs spring.mail.host (and usually spring.mail.port)");
        }
        // No "@" also catches an unset ${VARIABLE}, which Spring leaves in the value as it is.
        if (settings.from() == null || !settings.from().contains("@")) {
            throw new IllegalStateException("phd.mail.transport=smtp needs phd.mail.from, an e-mail address");
        }
        if (redirected(settings) && !settings.redirectTo().contains("@")) {
            throw new IllegalStateException("phd.mail.redirect-to is not an e-mail address");
        }
        this.settings = settings;
    }

    private static boolean redirected(MailSettings settings) {
        return settings.redirectTo() != null && !settings.redirectTo().isBlank();
    }

    @Override
    public void send(MailMessage message) {
        try {
            MimeMessage mime = sender.createMimeMessage();
            // Multipart only when there is an HTML alternative; UTF-8 always, for Cyrillic.
            MimeMessageHelper helper = new MimeMessageHelper(mime, message.hasHtml(), StandardCharsets.UTF_8.name());
            if (settings.fromName() != null && !settings.fromName().isBlank()) {
                helper.setFrom(settings.from(), settings.fromName());
            } else {
                helper.setFrom(settings.from());
            }
            if (settings.replyTo() != null && !settings.replyTo().isBlank()) {
                helper.setReplyTo(settings.replyTo());
            }
            if (redirected(settings)) {
                helper.setTo(settings.redirectTo());
                helper.setSubject("[" + message.to() + "] " + message.subject());
            } else {
                helper.setTo(message.to());
                helper.setSubject(message.subject());
            }
            if (message.hasHtml()) {
                helper.setText(message.textBody(), message.htmlBody());
            } else {
                helper.setText(message.textBody());
            }
            sender.send(mime);
            log.info("mail sent: to={} subject=\"{}\"", message.maskedRecipient(), message.subject());
        } catch (MessagingException | UnsupportedEncodingException | MailException e) {
            // The cause's text can contain the full address; the dispatcher stores it on the
            // outbox row (which already holds the address), so it is not logged here.
            throw new MailDeliveryException("could not send the mail to " + message.maskedRecipient(), e);
        }
    }
}
