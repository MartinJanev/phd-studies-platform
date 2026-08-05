package mk.ukim.finki.phd.service;

import java.time.LocalDate;

/**
 * Candidate self-registration (spec: "Регистрација / најава", and "внес на лични и
 * контакт податоци" as part of the application form).
 *
 * <p>Creates the {@code candidate} record and the {@code app_user} account together: the
 * schema requires a CANDIDATE account to be linked to a candidate row, so the two are
 * only ever created as a pair.
 */
public interface RegistrationService {

    void register(String username, String rawPassword,
                  String firstName, String lastName, String email, String phone,
                  LocalDate dateOfBirth, String citizenship,
                  String identityDocumentType, String identityDocumentNumber);

    /**
     * Thrown when registration is refused for a reason the person filling in the form can
     * do something about — a username or e-mail that is already taken.
     *
     * <p>Carries an <strong>i18n key</strong>, never a display string: user-facing text is
     * Macedonian via {@code messages*.properties} (CLAUDE.md), and a service has no business
     * choosing the language its caller renders in.
     */
    class RegistrationRefusedException extends RuntimeException {

        private final String messageKey;

        public RegistrationRefusedException(String messageKey) {
            super(messageKey); // the key is also what lands in the log
            this.messageKey = messageKey;
        }

        /** A key present in all three message bundles. */
        public String getMessageKey() {
            return messageKey;
        }
    }
}
