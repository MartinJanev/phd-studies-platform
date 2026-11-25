package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.CandidateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.MessageSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Candidate self-registration, against real PostgreSQL.
 *
 * <p>Covers the rejection paths as well as the happy one — the rejections are
 * what get audited, and an untested rejection is a defect. Also asserts that every key a
 * rejection carries actually resolves in both language bundles, since a missing key is only
 * discovered by a user otherwise.
 */
@SpringBootTest
@Testcontainers
class RegistrationServiceTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired RegistrationService service;
    @Autowired CandidateRepository candidates;
    @Autowired AppUserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired MessageSource messages;
    @Autowired JdbcTemplate jdbc;

    @SuppressWarnings("deprecation") // Locale.of(..) is Java 19+; this project is on 17
    private static final Locale MK = new Locale("mk");
    private static final Locale EN = Locale.ENGLISH;

    @BeforeEach
    void clean() {
        jdbc.execute("""
            TRUNCATE app_user, application_status_change, prior_education, application,
                     call_study_program, candidate, call, study_program RESTART IDENTITY CASCADE
            """);
    }

    private void register(String username, String email) {
        service.register(username, "lozinka", "Ана", "Стојанова", email, "070123456",
                LocalDate.of(1998, 4, 12), "MK", "NATIONAL_ID", "1204998455012");
    }

    @Test
    void creates_the_candidate_and_the_account_together() {
        register("ana", "ana@example.mk");

        Candidate candidate = candidates.findByEmailIgnoreCase("ana@example.mk").orElseThrow();
        assertThat(candidate.getFirstName()).isEqualTo("Ана");
        assertThat(candidate.getLastName()).isEqualTo("Стојанова");
        assertThat(candidate.getDateOfBirth()).isEqualTo(LocalDate.of(1998, 4, 12));

        AppUser user = users.findByUsernameIgnoreCase("ana").orElseThrow();
        assertThat(user.getRole()).isEqualTo("CANDIDATE");
        assertThat(user.getActive()).isTrue();
        assertThat(user.getCanActAsAnyRole()).isFalse();
        // The schema requires a CANDIDATE account to link to a candidate row.
        assertThat(user.getCandidate().getId()).isEqualTo(candidate.getId());
    }

    @Test
    void never_stores_the_raw_password() {
        register("ana", "ana@example.mk");

        AppUser user = users.findByUsernameIgnoreCase("ana").orElseThrow();
        assertThat(user.getPasswordHash()).isNotEqualTo("lozinka");
        assertThat(encoder.matches("lozinka", user.getPasswordHash())).isTrue();
    }

    @Test
    void upper_cases_citizenship_to_the_ISO_shape_the_database_expects() {
        service.register("ana", "lozinka", "Ана", "Стојанова", "ana@example.mk", null,
                LocalDate.of(1998, 4, 12), "mk", "NATIONAL_ID", "1204998455012");

        assertThat(candidates.findByEmailIgnoreCase("ana@example.mk").orElseThrow()
                .getCitizenship()).isEqualTo("MK");
    }

    @Test
    void stores_a_blank_phone_as_null_rather_than_an_empty_string() {
        service.register("ana", "lozinka", "Ана", "Стојанова", "ana@example.mk", "   ",
                LocalDate.of(1998, 4, 12), "MK", "NATIONAL_ID", "1204998455012");

        assertThat(candidates.findByEmailIgnoreCase("ana@example.mk").orElseThrow()
                .getPhone()).isNull();
    }

    @Nested
    class Rejections {

        @Test
        void refuses_a_duplicate_username() {
            register("ana", "ana@example.mk");

            assertThatThrownBy(() -> register("ana", "different@example.mk"))
                    .isInstanceOf(RegistrationService.RegistrationRefusedException.class)
                    .extracting(e -> ((RegistrationService.RegistrationRefusedException) e).getMessageKey())
                    .isEqualTo("register.error.usernameTaken");
        }

        @Test
        void refuses_a_duplicate_username_regardless_of_case() {
            register("ana", "ana@example.mk");

            assertThatThrownBy(() -> register("ANA", "different@example.mk"))
                    .isInstanceOf(RegistrationService.RegistrationRefusedException.class);
        }

        @Test
        void refuses_a_duplicate_email() {
            register("ana", "ana@example.mk");

            assertThatThrownBy(() -> register("druga", "ana@example.mk"))
                    .isInstanceOf(RegistrationService.RegistrationRefusedException.class)
                    .extracting(e -> ((RegistrationService.RegistrationRefusedException) e).getMessageKey())
                    .isEqualTo("register.error.emailTaken");
        }

        @Test
        void refuses_a_duplicate_email_regardless_of_case() {
            register("ana", "ana@example.mk");

            assertThatThrownBy(() -> register("druga", "ANA@EXAMPLE.MK"))
                    .isInstanceOf(RegistrationService.RegistrationRefusedException.class);
        }

        @Test
        void a_refused_registration_writes_nothing() {
            register("ana", "ana@example.mk");

            assertThatThrownBy(() -> register("ana", "different@example.mk"))
                    .isInstanceOf(RegistrationService.RegistrationRefusedException.class);

            assertThat(users.count()).isEqualTo(1);
            assertThat(candidates.count()).isEqualTo(1);
        }
    }

    /**
     * A rejection carries an i18n key, never display text (user-facing strings are
     * Macedonian via keys). A key that is missing from a bundle would otherwise surface to a
     * candidate as a raw key or an exception.
     */
    @Nested
    class MessageKeys {

        @Test
        void every_registration_error_key_resolves_in_both_languages() {
            for (String key : new String[]{
                    "register.error.usernameTaken",
                    "register.error.emailTaken",
                    "register.error.unknown"}) {

                assertThat(messages.getMessage(key, null, MK))
                        .as("Macedonian text for %s", key)
                        .isNotBlank()
                        .isNotEqualTo(key);

                assertThat(messages.getMessage(key, null, EN))
                        .as("English text for %s", key)
                        .isNotBlank()
                        .isNotEqualTo(key);
            }
        }

        @Test
        void the_two_languages_are_actually_different_text() {
            // Guards against an English string being pasted into the Macedonian bundle,
            // which resolves fine and silently ships untranslated text.
            assertThat(messages.getMessage("register.error.usernameTaken", null, MK))
                    .isNotEqualTo(messages.getMessage("register.error.usernameTaken", null, EN));
        }
    }
}
