package mk.ukim.finki.phd.web.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns an exception a controller caught into the i18n key of the message to show — never the
 * exception's own text, which is often a raw PostgreSQL message (TX.3). In order:
 * <ol>
 *   <li>a message that is itself a key in the bundles — services throw those on purpose;</li>
 *   <li>a violated database constraint with a key {@code constraint.<name>} — PostgreSQL names
 *       the constraint in its message, so a rule the database enforces can say what it means;</li>
 *   <li>otherwise the caller's fallback, which names the action that failed. The raw text goes
 *       to the log, where a developer can read it.</li>
 * </ol>
 * The whole cause chain is searched, since Spring and Hibernate wrap the database's exception.
 */
@Component
public class ErrorKeys {

    private static final Logger log = LoggerFactory.getLogger(ErrorKeys.class);
    private static final Pattern CONSTRAINT = Pattern.compile("constraint \"(\\w+)\"");

    private final MessageSource messages;

    public ErrorKeys(MessageSource messages) {
        this.messages = messages;
    }

    public String of(Throwable e, String fallback) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            String m = t.getMessage();
            if (m == null) continue;
            if (!m.contains(" ") && exists(m)) return m;
            Matcher c = CONSTRAINT.matcher(m);
            if (c.find() && exists("constraint." + c.group(1))) return "constraint." + c.group(1);
        }
        log.warn("answered with {} instead of the exception's text", fallback, e);
        return fallback;
    }

    private boolean exists(String key) {
        return messages.getMessage(key, null, null, Locale.ROOT) != null;
    }
}
