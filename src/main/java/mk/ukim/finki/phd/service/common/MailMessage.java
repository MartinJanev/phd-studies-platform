package mk.ukim.finki.phd.service.common;

import java.util.Objects;

/**
 * One e-mail to one recipient. One recipient per message on purpose: each mail can be
 * personal ("you present 3rd"), and nobody sees anyone else's address.
 *
 * @param to       the recipient's address, taken from {@code app_user.email} when the mail is sent (E2)
 * @param subject  already localised, never blank
 * @param textBody plain-text body, always present: some clients and every screen reader read only this
 * @param htmlBody optional HTML alternative; {@code null} sends plain text only
 */
public record MailMessage(String to, String subject, String textBody, String htmlBody) {

    public MailMessage {
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(textBody, "textBody");
        if (to.isBlank()) throw new IllegalArgumentException("a mail needs a recipient");
        if (subject.isBlank()) throw new IllegalArgumentException("a mail needs a subject");
    }

    /** A plain-text mail. */
    public static MailMessage text(String to, String subject, String textBody) {
        return new MailMessage(to, subject, textBody, null);
    }

    public boolean hasHtml() {
        return htmlBody != null && !htmlBody.isBlank();
    }

    /**
     * The address for a log line: first letter and domain only ({@code a***@finki.ukim.mk}).
     * Enough to tell two recipients apart while debugging, not enough to harvest addresses.
     */
    public String maskedRecipient() {
        int at = to.indexOf('@');
        if (at <= 0) return "***";
        return to.charAt(0) + "***" + to.substring(at);
    }

    /** Never prints the body or the full address, so a stray log of the record stays safe. */
    @Override
    public String toString() {
        return "MailMessage[to=" + maskedRecipient() + ", subject=" + subject
                + ", html=" + hasHtml() + "]";
    }
}
