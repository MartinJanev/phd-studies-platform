package mk.ukim.finki.phd.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.Set;

/**
 * Turns on {@link MailSettings} and {@link MailDispatchSettings}. Which {@code Mailer} runs is decided by
 * {@code phd.mail.transport} on the implementations themselves ({@code LoggingMailer},
 * {@code SmtpMailer}); this only refuses a value neither of them answers to, which would
 * otherwise leave the application with no mailer and an unhelpful error much later.
 */
@Configuration
@EnableConfigurationProperties({MailSettings.class, MailDispatchSettings.class})
public class MailConfig {

    static final Set<String> TRANSPORTS = Set.of("log", "smtp");

    public MailConfig(MailSettings settings) {
        if (!TRANSPORTS.contains(settings.transport())) {
            throw new IllegalStateException("phd.mail.transport must be one of " + TRANSPORTS
                    + ", not '" + settings.transport() + "'");
        }
    }
}
