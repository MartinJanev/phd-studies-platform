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

    /** Thrown when the username or e-mail is already taken. */
    class UsernameTakenException extends RuntimeException {
        public UsernameTakenException(String message) {
            super(message);
        }
    }
}
