package mk.ukim.finki.phd.service.common.impl;

import mk.ukim.finki.phd.config.MailDispatchSettings;
import mk.ukim.finki.phd.model.common.NotificationOutbox;
import mk.ukim.finki.phd.repository.common.NotificationOutboxRepository;
import mk.ukim.finki.phd.service.common.MailRenderer;
import mk.ukim.finki.phd.service.common.Mailer;
import mk.ukim.finki.phd.service.common.NotificationService.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;

/**
 * Sends the outbox (A42.8d). Run by {@code MailDispatchSchedule}; the only caller of {@link Mailer}.
 *
 * <p><b>One transaction per mail, not per batch.</b> A row is claimed with
 * {@code FOR UPDATE SKIP LOCKED}, sent, and its outcome committed before the next is claimed. Two
 * running instances therefore never take the same row, and one mail's outcome never depends on
 * another's. Sending cannot be rolled back, so delivery is <em>at least once</em>: a crash between
 * the mail server accepting a mail and the commit sends that one mail again, never a whole batch.
 *
 * <p><b>Outcomes.</b> SENT; NO_ADDRESS when the account has no address (not an attempt); after a
 * failure PENDING again with a doubling wait, and FAILED after {@code max-attempts}. The address
 * is read from {@code app_user} on every attempt, so a corrected one is picked up by the retry.
 */
@Service
public class NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);

    /** The doubling stops here, whatever {@code max-attempts} is set to. */
    static final Duration LONGEST_WAIT = Duration.ofDays(1);

    private final NotificationOutboxRepository outbox;
    private final MailRenderer renderer;   // null until A42.8e provides one
    private final Mailer mailer;
    private final MailDispatchSettings settings;
    private final TransactionTemplate tx;
    private volatile boolean stopping;

    public NotificationDispatcher(NotificationOutboxRepository outbox, ObjectProvider<MailRenderer> renderer,
                                  Mailer mailer, MailDispatchSettings settings,
                                  PlatformTransactionManager txManager) {
        this.outbox = outbox;
        this.renderer = renderer.getIfAvailable();
        this.mailer = mailer;
        this.settings = settings;
        this.tx = new TransactionTemplate(txManager);
        if (this.renderer == null) {
            log.warn("no MailRenderer (A42.8e): outbox mails are kept PENDING and not sent");
        }
    }

    /**
     * Handle the mails that are due, oldest first, up to {@code batch-size}.
     *
     * @return how many rows were handled, whatever their outcome
     */
    public int dispatchDue() {
        if (renderer == null) return 0;
        int handled = 0;
        while (!stopping && handled < settings.batchSize() && Boolean.TRUE.equals(tx.execute(s -> dispatchNext()))) {
            handled++;
        }
        return handled;
    }

    /** On shutdown finish the mail in hand, not the batch; the rest stays PENDING for the next start. */
    @EventListener(ContextClosedEvent.class)
    void stop() {
        stopping = true;
    }

    /** Claim and handle one due mail; false when none is left (or another instance holds the rest). */
    private boolean dispatchNext() {
        NotificationOutbox mail = outbox.lockNextDue(Instant.now()).orElse(null);
        if (mail == null) return false;

        String email = mail.getRecipient().getEmail();
        String address = email == null ? "" : email.strip();
        if (address.isEmpty()) {
            mail.markNoAddress();
            return true;
        }

        // Written before sending: if the database refuses the row, it does so while nothing has gone out.
        mail.beginAttempt(address);
        outbox.flush();
        try {
            mailer.send(renderer.render(new Notification(mail.getTemplate(), mail.getParams(),
                    mail.getLocale(), mail.getSourceType(), mail.getSourceId()), address));
            mail.markSent(Instant.now());
        } catch (RuntimeException e) {
            recordFailure(mail, e);
        }
        return true;
    }

    private void recordFailure(NotificationOutbox mail, RuntimeException e) {
        // The reason can contain the full address, so it goes on the row and not in the log (E7).
        if (mail.getAttempts() >= settings.maxAttempts()) {
            mail.markFailed(reason(e));
            log.warn("mail {} ({}) given up after {} attempts; see notification_outbox.last_error",
                    mail.getId(), mail.getTemplate(), mail.getAttempts());
        } else {
            mail.retryAt(Instant.now().plus(waitAfter(mail.getAttempts())), reason(e));
            log.info("mail {} ({}) failed, attempt {} of {}; next at {}", mail.getId(), mail.getTemplate(),
                    mail.getAttempts(), settings.maxAttempts(), mail.getNextAttemptAt());
        }
    }

    /** {@code first-retry}, doubled after each further failed attempt. */
    private Duration waitAfter(int attempts) {
        Duration wait = settings.firstRetry();
        for (int i = 1; i < attempts && wait.compareTo(LONGEST_WAIT) < 0; i++) wait = wait.multipliedBy(2);
        return wait.compareTo(LONGEST_WAIT) < 0 ? wait : LONGEST_WAIT;
    }

    /** The whole cause chain: what the mail server said is usually at the bottom of it. */
    private static String reason(Throwable e) {
        StringBuilder s = new StringBuilder(e.toString());
        for (Throwable c = e.getCause(); c != null; c = c.getCause()) s.append("\ncaused by: ").append(c);
        return s.toString().replace("\0", "");   // PostgreSQL text cannot hold NUL
    }
}
