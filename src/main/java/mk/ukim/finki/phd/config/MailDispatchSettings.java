package mk.ukim.finki.phd.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * How the outbox is sent (A42.8d), {@code phd.mail.dispatch.*}.
 *
 * @param enabled     whether the scheduled job runs at all; off in the tests, which call the dispatcher themselves
 * @param interval    pause between the end of one run and the start of the next
 * @param batchSize   the most mails one run handles, so a large announcement does not flood the relay
 * @param maxAttempts attempts before a mail is FAILED
 * @param firstRetry  wait after the first failed attempt; it doubles after each further one. With the
 *                    defaults the last attempt comes about 8½ hours after the first, so a mail
 *                    server may be down for a working day's length without losing mail
 */
@ConfigurationProperties("phd.mail.dispatch")
public record MailDispatchSettings(@DefaultValue("true") boolean enabled,
                                   @DefaultValue("30s") Duration interval,
                                   @DefaultValue("50") int batchSize,
                                   @DefaultValue("10") int maxAttempts,
                                   @DefaultValue("1m") Duration firstRetry) {

    public MailDispatchSettings {
        if (interval.isNegative() || interval.isZero()) throw new IllegalArgumentException("phd.mail.dispatch.interval must be positive");
        if (batchSize < 1) throw new IllegalArgumentException("phd.mail.dispatch.batch-size must be at least 1");
        if (maxAttempts < 1) throw new IllegalArgumentException("phd.mail.dispatch.max-attempts must be at least 1");
        if (firstRetry.isNegative() || firstRetry.isZero()) throw new IllegalArgumentException("phd.mail.dispatch.first-retry must be positive");
    }
}
