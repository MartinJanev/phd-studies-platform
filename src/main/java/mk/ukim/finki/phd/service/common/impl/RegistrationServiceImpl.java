package mk.ukim.finki.phd.service.common.impl;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.CandidateRepository;
import mk.ukim.finki.phd.service.common.RegistrationService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
public class RegistrationServiceImpl implements RegistrationService {

    private final CandidateRepository candidates;
    private final AppUserRepository users;
    private final PasswordEncoder encoder;

    public RegistrationServiceImpl(CandidateRepository candidates, AppUserRepository users,
                                   PasswordEncoder encoder) {
        this.candidates = candidates;
        this.users = users;
        this.encoder = encoder;
    }

    @Override
    @Transactional
    public void register(String username, String rawPassword,
                         String firstName, String lastName, String email, String phone,
                         LocalDate dateOfBirth, String citizenship,
                         String identityDocumentType, String identityDocumentNumber) {

        // Checked here for a clear message; the database enforces both anyway, with a
        // case-insensitive unique index on username and on candidate e-mail.
        if (users.findByUsernameIgnoreCase(username).isPresent()) {
            throw new RegistrationRefusedException("register.error.usernameTaken");
        }
        if (candidates.findByEmailIgnoreCase(email).isPresent()) {
            throw new RegistrationRefusedException("register.error.emailTaken");
        }

        Candidate candidate = new Candidate();
        candidate.setFirstName(firstName);
        candidate.setLastName(lastName);
        candidate.setEmail(email);
        candidate.setPhone(phone == null || phone.isBlank() ? null : phone);
        candidate.setDateOfBirth(dateOfBirth);
        // ISO 3166-1 alpha-2, upper case — the DB checks the shape (Art. 24 allows
        // foreign nationals, so this is not assumed to be MK).
        candidate.setCitizenship(citizenship == null ? null : citizenship.toUpperCase());
        candidate.setIdentityDocumentType(identityDocumentType);
        candidate.setIdentityDocumentNumber(identityDocumentNumber);
        candidate = candidates.save(candidate);

        AppUser user = new AppUser();
        user.setUsername(username);
        user.setPasswordHash(encoder.encode(rawPassword));
        user.setFullName(firstName + " " + lastName);
        user.setEmail(email);
        user.setRole("CANDIDATE");
        // The schema requires a CANDIDATE account to link to a candidate row, so the two
        // are only ever created together.
        user.setCandidate(candidate);
        user.setActive(true);
        user.setCanActAsAnyRole(false);
        users.saveAndFlush(user);
    }
}
