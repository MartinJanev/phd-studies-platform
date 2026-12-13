package mk.ukim.finki.phd.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Our own mail settings, {@code phd.mail.*}. The SMTP connection itself (host, port, user,
 * password, TLS) stays in Spring's {@code spring.mail.*}, so nothing is configured twice.
 *
 * <p>Not named {@code MailProperties}: Spring Boot already has a class by that name for
 * {@code spring.mail.*}, and two would be confused in every import.
 *
 * @param transport {@code log} (default) or {@code smtp}; selects the {@code Mailer} bean
 * @param from      the sender address. Required for {@code smtp}. FINKI has to provide it (open question E6)
 * @param fromName  optional display name shown next to {@code from}, e.g. "ФИНКИ — Докторски студии"
 * @param replyTo   optional address replies should go to, e.g. the служба's, if {@code from} is a no-reply box
 * @param redirectTo optional, for testing with demo data: every mail goes to this address instead of its
 *                  recipient, who is named in the subject. Never set it in production
 */
@ConfigurationProperties("phd.mail")
public record MailSettings(String transport, String from, String fromName, String replyTo, String redirectTo) {

    public MailSettings {
        if (transport == null || transport.isBlank()) transport = "log";
    }
}
