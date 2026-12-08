package mk.ukim.finki.phd.service.admission;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * T0.3 — accrediting mentors onto a конкурс/programme with a place count each
 * ("број на места по ментор"), and the two ways that list may not be edited: you cannot
 * withdraw a mentor who is supervising someone, and you cannot cut their places below the
 * number already taken. Both would leave the V3 capacity trigger reconciling against a
 * number smaller than the admissions already made (Art. 20(3)).
 *
 * <p>Not {@code @Transactional} — see {@link CallConfigurationTest}.
 */
@SpringBootTest
@Testcontainers
class MentorAccreditationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    private static final long CSP = 1L;
    private static final long BILJANA = 1L;
    private static final long GORAN = 2L;
    private static final long RETIRED = 3L;

    @Autowired MentorService mentors;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE mentor_consent, app_user, call_study_program_mentor, application, call_study_program,
                     candidate, call, mentor, professor, study_program RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Информатика','Informatics',3,180);

            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, selection_criteria)
            VALUES (1,'2026/2027','Конкурс','Call','PUBLISHED', DATE '2026-03-01', DATE '2026-10-01',
                    TIMESTAMPTZ '2026-04-30 23:59+02', TIMESTAMPTZ '2026-05-15 12:00+02',
                    TIMESTAMPTZ '2026-05-25 23:59+02', TIMESTAMPTZ '2026-06-10 12:00+02',
                    TIMESTAMPTZ '2026-09-15 23:59+02', 'Просек и истражувачки интерес.');

            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2');

            -- The person and the accreditation are separate rows since V22.
            INSERT INTO professor (id, first_name, last_name, email, title) VALUES
              (1,'Билјана','Тојтовска','biljana@finki.ukim.mk','проф. д-р'),
              (2,'Горан','Велинов','goran@finki.ukim.mk','проф. д-р'),
              (3,'Пензиониран','Ментор','retired@finki.ukim.mk','проф. д-р');

            INSERT INTO mentor (id, professor_id, active) VALUES
              (1,1,TRUE),
              (2,2,TRUE),
              (3,3,FALSE);

            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number) VALUES
              (1,'Ана','Стојанова','ana@example.mk', DATE '1998-04-12','MK','NATIONAL_ID','1204998455012'),
              (2,'Марко','Петров','marko@example.mk', DATE '1997-02-03','MK','NATIONAL_ID','0302997455011');
            """);
    }

    /**
     * An application occupying one of the mentor's places. Inserted directly at
     * FINAL_ACCEPTED: V2's guard governs UPDATEs rather than INSERTs, and of the three
     * occupying statuses in V3 only this one carries no mentor-consent precondition —
     * which cannot be satisfied on an INSERT anyway, since mentor_consent references the
     * application row that does not exist yet.
     */
    private void admit(long applicationId, long candidateId, long mentorId) {
        jdbc.update("""
            INSERT INTO application (id, candidate_id, call_study_program_id, application_code,
                                     status, submitted_at, proposed_mentor_id)
            VALUES (?, ?, 1, ?, 'FINAL_ACCEPTED', TIMESTAMPTZ '2026-04-20 10:00+02', ?)
            """, applicationId, candidateId, "INF-000" + applicationId, mentorId);
    }

    @Test
    void accreditingAddsAMentorWithPlaces() {
        mentors.accredit(CSP, BILJANA, 3);

        var accredited = mentors.accreditedFor(CSP);
        assertThat(accredited).hasSize(1);
        assertThat(accredited.get(0).displayName()).isEqualTo("проф. д-р Билјана Тојтовска");
        assertThat(accredited.get(0).slots()).isEqualTo(3);
        assertThat(accredited.get(0).used()).isZero();
        assertThat(accredited.get(0).free()).isEqualTo(3);
    }

    @Test
    void accreditingAgainChangesThePlaceCountRatherThanDuplicating() {
        mentors.accredit(CSP, BILJANA, 3);
        mentors.accredit(CSP, BILJANA, 5);

        assertThat(mentors.accreditedFor(CSP)).hasSize(1);
        assertThat(mentors.accreditedFor(CSP).get(0).slots()).isEqualTo(5);
    }

    @Test
    void aMentorNeedsAtLeastOnePlace() {
        assertThatThrownBy(() -> mentors.accredit(CSP, BILJANA, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(mentors.accreditedFor(CSP)).isEmpty();
    }

    @Test
    void onlyActiveAndNotYetAccreditedMentorsAreOffered() {
        assertThat(mentors.availableToAccredit(CSP))
                .extracting(m -> m.getId())
                .containsExactlyInAnyOrder(BILJANA, GORAN);   // the retired one is excluded

        mentors.accredit(CSP, BILJANA, 3);
        assertThat(mentors.availableToAccredit(CSP))
                .extracting(m -> m.getId())
                .containsExactly(GORAN);
    }

    @Test
    void anInactiveMentorCannotBeAccredited() {
        assertThatThrownBy(() -> mentors.accredit(CSP, RETIRED, 3))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not active");
    }

    @Test
    void takenPlacesAreCountedAndSubtracted() {
        mentors.accredit(CSP, BILJANA, 3);
        admit(1L, 1L, BILJANA);
        admit(2L, 2L, BILJANA);

        var biljana = mentors.accreditedFor(CSP).get(0);
        assertThat(biljana.used()).isEqualTo(2);
        assertThat(biljana.free()).isEqualTo(1);
    }

    @Test
    void anUnusedAccreditationCanBeWithdrawn() {
        mentors.accredit(CSP, BILJANA, 3);
        mentors.withdrawAccreditation(CSP, BILJANA);

        assertThat(mentors.accreditedFor(CSP)).isEmpty();
        assertThat(mentors.availableToAccredit(CSP)).extracting(m -> m.getId()).contains(BILJANA);
    }

    @Test
    void aMentorSupervisingSomeoneCannotBeWithdrawn() {
        mentors.accredit(CSP, BILJANA, 3);
        admit(1L, 1L, BILJANA);

        assertThatThrownBy(() -> mentors.withdrawAccreditation(CSP, BILJANA))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("admitted under this mentor");
        assertThat(mentors.accreditedFor(CSP)).hasSize(1);
    }

    @Test
    void placesCannotBeCutBelowThoseAlreadyTaken() {
        mentors.accredit(CSP, BILJANA, 3);
        admit(1L, 1L, BILJANA);
        admit(2L, 2L, BILJANA);

        assertThatThrownBy(() -> mentors.accredit(CSP, BILJANA, 1))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already taken");

        // Cutting to exactly what is taken is fine — it just closes the mentor to new ones.
        mentors.accredit(CSP, BILJANA, 2);
        assertThat(mentors.accreditedFor(CSP).get(0).free()).isZero();
    }

    /** The count must match V3's: only occupying statuses take a place. */
    @Test
    void anApplicationThatIsNotAdmittedTakesNoPlace() {
        mentors.accredit(CSP, BILJANA, 3);
        jdbc.update("""
            INSERT INTO application (id, candidate_id, call_study_program_id, application_code,
                                     status, submitted_at, proposed_mentor_id)
            VALUES (1, 1, 1, 'INF-0001', 'SUBMITTED', TIMESTAMPTZ '2026-04-20 10:00+02', ?)
            """, BILJANA);

        assertThat(mentors.accreditedFor(CSP).get(0).used()).isZero();
        mentors.withdrawAccreditation(CSP, BILJANA);   // and so it does not block withdrawal
        assertThat(mentors.accreditedFor(CSP)).isEmpty();
    }

    /** Art. 20(3), enforced by V3: the database refuses the admission itself. */
    @Test
    void theDatabaseRefusesAnAdmissionBeyondAMentorsPlaces() {
        mentors.accredit(CSP, BILJANA, 1);
        admit(1L, 1L, BILJANA);

        assertThatThrownBy(() -> admit(2L, 2L, BILJANA))
                .hasMessageContaining("capacity exceeded");
    }

    // ── Art. 31: a consent that has had legal effect is frozen (RC.10) ────────────────────

    private void mentorAccount() {
        jdbc.update("""
            INSERT INTO app_user (username, password_hash, full_name, email, role, active, mentor_id)
            VALUES ('biljana', 'x', 'Билјана', 'b@finki.mk', 'MENTOR', TRUE, 1)
            """);
    }

    private void consent(long applicationId, String stage) {
        jdbc.update("INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (?, 1, ?, TRUE)",
                applicationId, stage);
    }

    @Test
    void anInitialConsentCannotBeTakenBackOnceTheCandidateIsAdmitted() {
        // Art. 31: the mentor „потпишува“ the initial consent; V3 admitted the candidate on
        // the strength of it. Withdrawing it afterwards would leave an admission with no
        // consent behind it.
        mentors.accredit(CSP, BILJANA, 3);
        mentorAccount();
        admit(1L, 1L, BILJANA);
        consent(1L, "INITIAL");

        assertThatThrownBy(() -> mentors.recordConsent(1L, "biljana", "INITIAL", false, null))
                .hasMessage("mentor.error.consent-frozen");
        // mentor_consent_frozen_tg: not by hand either
        assertThatThrownBy(() -> jdbc.update("UPDATE mentor_consent SET granted = FALSE WHERE application_id = 1"))
                .hasStackTraceContaining("чл. 31");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM mentor_consent WHERE application_id = 1"))
                .hasStackTraceContaining("чл. 31");
    }

    @Test
    void theFinalConsentStaysOpenUntilEnrollment() {
        mentors.accredit(CSP, BILJANA, 3);
        mentorAccount();
        admit(1L, 1L, BILJANA);
        consent(1L, "FINAL");

        mentors.recordConsent(1L, "biljana", "FINAL", false, "changed my mind before enrollment");

        assertThat(jdbc.queryForObject(
                "SELECT granted FROM mentor_consent WHERE application_id = 1 AND stage = 'FINAL'",
                Boolean.class)).isFalse();
    }

    @Test
    void aFrozenConsentStillGoesWithItsApplication() {
        // ON DELETE CASCADE: during the cascade the application row is already gone.
        mentors.accredit(CSP, BILJANA, 3);
        admit(1L, 1L, BILJANA);
        consent(1L, "INITIAL");

        jdbc.update("DELETE FROM application WHERE id = 1");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM mentor_consent", Integer.class)).isZero();
    }
}
