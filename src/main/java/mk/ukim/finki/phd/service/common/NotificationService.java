package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.common.InAppNotice;
import mk.ukim.finki.phd.model.common.NotificationOutbox;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Tells people that something happened (A42.8c): an in-app notice for each account, and an
 * e-mail for each distinct address. The only way a service notifies anyone.
 *
 * <p><b>In the caller's transaction, and only there.</b> {@link #enqueue} refuses to run
 * without one ({@code Propagation.MANDATORY}): the notices and the outbox rows are written with
 * the status change that causes them, so a rollback leaves neither. Nothing is sent here; the
 * dispatcher (A42.8d) sends the outbox later, after the commit.
 *
 * <p><b>Recipients are accounts</b> (E2). A candidate or a mentor is resolved to its
 * {@code app_user}; the address used is {@code app_user.email}, never the copy on
 * {@code candidate} / {@code mentor} / {@code professor}. Someone without an account, or whose
 * account is inactive, gets nothing and is returned in {@link Result#unreachable()} (E3), for
 * the caller or the coordinator's screen to flag.
 *
 * <p><b>Duplicates.</b> One notice per account, however many times it is named. One mail per
 * address, compared as {@code lower(email)}: a person with two accounts on the same address
 * (E4, e.g. mentor + coordinator) sees the notice in both but is mailed once.
 *
 * <p><b>Mail can be switched off per template</b> (E5) with {@code phd.mail.disabled-templates}.
 * The notice is still written; only the outbox row is not.
 */
public interface NotificationService {

    /** Template keys: file-name safe, as V55/V56 check. */
    Pattern TEMPLATE = Pattern.compile("^[a-z][a-z0-9_-]*$");
    /** Source types: a table name, as V55/V56 check. */
    Pattern SOURCE_TYPE = Pattern.compile("^[a-z][a-z0-9_]*$");
    /** The UI's two languages (messages_mk / messages_en). */
    Set<String> LOCALES = Set.of("mk", "en");
    String DEFAULT_LOCALE = "mk";

    /**
     * Write the notices and outbox rows for {@code notification} to {@code recipients}, in the
     * caller's transaction.
     *
     * @throws org.springframework.transaction.IllegalTransactionStateException without a transaction
     */
    Result enqueue(Notification notification, Collection<? extends Recipient> recipients);

    /**
     * What to say: the template (in {@code templates/mail/} and {@code messages*.properties},
     * A42.8e; built by a factory such as {@code ActivityNotifications}), its parameters, the mail's language, and optionally the row that caused it.
     */
    record Notification(String template, Map<String, String> params, String locale,
                        String sourceType, Long sourceId) {

        public Notification {
            if (template == null || !TEMPLATE.matcher(template).matches()) {
                throw new IllegalArgumentException("not a template key: " + template);
            }
            Map<String, String> copy = new LinkedHashMap<>();
            (params == null ? Map.<String, String>of() : params).forEach((k, v) ->
                    copy.put(Objects.requireNonNull(k, "param name"), Objects.requireNonNull(v, "param " + k)));
            params = Collections.unmodifiableMap(copy);
            locale = locale == null ? DEFAULT_LOCALE : locale;
            if (!LOCALES.contains(locale)) {
                throw new IllegalArgumentException("not a UI language: " + locale);
            }
            if ((sourceType == null) != (sourceId == null)) {
                throw new IllegalArgumentException("a source needs both its type and its id");
            }
            if (sourceType != null && !SOURCE_TYPE.matcher(sourceType).matches()) {
                throw new IllegalArgumentException("not a source type: " + sourceType);
            }
        }

        public static Notification of(String template, Map<String, String> params) {
            return new Notification(template, params, DEFAULT_LOCALE, null, null);
        }

        /** The same, caused by row {@code id} of table {@code type}. */
        public Notification about(String type, long id) {
            return new Notification(template, params, locale, type, id);
        }

        /** The same, mailed in {@code locale}. */
        public Notification in(String locale) {
            return new Notification(template, params, locale, sourceType, sourceId);
        }
    }

    /** Who to tell. Always ends at an {@code app_user}. */
    sealed interface Recipient {
        static Recipient user(long appUserId) { return new User(appUserId); }
        static Recipient candidate(long candidateId) { return new Candidate(candidateId); }
        static Recipient mentor(long mentorId) { return new Mentor(mentorId); }
    }

    record User(long appUserId) implements Recipient { }

    record Candidate(long candidateId) implements Recipient { }

    record Mentor(long mentorId) implements Recipient { }

    /**
     * What was written: the notices (one per account), the mails (one per address), and the
     * recipients nobody could be found for, in the order they were given.
     */
    record Result(List<InAppNotice> notices, List<NotificationOutbox> mails, List<Recipient> unreachable) { }
}
