package mk.ukim.finki.phd.service.admission;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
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
    private static final long DOCENT = 4L;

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
            -- 1: still taking applications. 2: its рок за пријавување is over (Art. 46(2)).
            -- 3: a DRAFT, not yet published, for the board's confirmation (Art. 8).
            VALUES (1,'2098/2099','Конкурс','Call','PUBLISHED', DATE '2098-03-01', DATE '2098-10-01',
                    TIMESTAMPTZ '2098-04-30 23:59+02', TIMESTAMPTZ '2098-05-15 12:00+02',
                    TIMESTAMPTZ '2098-05-25 23:59+02', TIMESTAMPTZ '2098-06-10 12:00+02',
                    TIMESTAMPTZ '2098-09-15 23:59+02', 'Просек и истражувачки интерес.'),
                   (2,'2020/2021','Конкурс','Call','PUBLISHED', DATE '2020-03-01', DATE '2020-10-01',
                    TIMESTAMPTZ '2020-04-30 23:59+02', TIMESTAMPTZ '2020-05-15 12:00+02',
                    TIMESTAMPTZ '2020-05-25 23:59+02', TIMESTAMPTZ '2020-06-10 12:00+02',
                    TIMESTAMPTZ '2020-09-15 23:59+02', 'Просек и истражувачки интерес.'),
                   (3,'2097/2098','Конкурс','Call','DRAFT', NULL, DATE '2097-10-01',
                    TIMESTAMPTZ '2097-04-30 23:59+02', TIMESTAMPTZ '2097-05-15 12:00+02',
                    TIMESTAMPTZ '2097-05-25 23:59+02', TIMESTAMPTZ '2097-06-10 12:00+02',
                    TIMESTAMPTZ '2097-09-15 23:59+02', 'Просек и истражувачки интерес.');

            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2'),
                   (2,2,1,10,60000,300,360,8.00,'B2'),
                   (3,3,1,10,60000,300,360,8.00,'B2');

            -- The person and the accreditation are separate rows since V22.
            INSERT INTO professor (id, first_name, last_name, email, title) VALUES
              (1,'Билјана','Тојтовска','biljana@finki.ukim.mk','проф. д-р'),
              (2,'Горан','Велинов','goran@finki.ukim.mk','проф. д-р'),
              (3,'Пензиониран','Ментор','retired@finki.ukim.mk','проф. д-р');
            -- Art. 45(1): a доцент may not be a mentor (V57).
            INSERT INTO professor (id, first_name, last_name, email, title, academic_rank) VALUES
              (4,'Доцент','Доцентски','docent@finki.ukim.mk','д-р','ASSISTANT');

            INSERT INTO mentor (id, professor_id, active) VALUES
              (1,1,TRUE),
              (2,2,TRUE),
              (3,3,FALSE),
              (4,4,TRUE);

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
    void aMentorArticle45DoesNotAllowIsNeitherOfferedNorAccredited() {
        assertThat(mentors.availableToAccredit(CSP)).extracting(m -> m.getId()).doesNotContain(DOCENT);

        assertThatThrownBy(() -> mentors.accredit(CSP, DOCENT, 3))
                .hasMessage("mentor.error.notEligible");
        assertThat(mentors.accreditedFor(CSP)).isEmpty();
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
    void a_mentors_quota_and_occupancy_are_shared_but_accreditations_are_programme_specific() {
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (2,'KNI','Компјутерски науки','Computer Science',3,180);
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (4,1,2,10,60000,300,360,8.00,'B2');
            """);

        mentors.accredit(CSP, BILJANA, 3);
        assertThatThrownBy(() -> mentors.accredit(4L, BILJANA, 2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(mentors.accreditedFor(CSP).get(0).slots()).isEqualTo(3);
        assertThat(mentors.accreditedFor(4L)).isEmpty();

        mentors.accredit(4L, BILJANA, 3);
        mentors.accredit(4L, BILJANA, 2);
        admit(1L, 1L, BILJANA);
        assertThat(mentors.accreditedFor(CSP).get(0).slots()).isEqualTo(2);
        assertThat(mentors.accreditedFor(4L).get(0).free()).isEqualTo(1);

        // call_study_program_mentor_quota_tg also rejects divergent quotas written directly.
        assertThatThrownBy(() -> jdbc.update("""
                UPDATE call_study_program_mentor SET slots = 3 WHERE call_study_program_id = 4 AND mentor_id = 1
                """)).hasStackTraceContaining("mentor places must agree across programmes");
        mentors.withdrawAccreditation(4L, BILJANA);
        assertThat(mentors.accreditedFor(4L)).isEmpty();
        assertThat(mentors.accreditedFor(CSP).get(0).used()).isEqualTo(1);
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
        // call_study_program_mentor_quota_write_tg keeps direct edits to the same bound.
        assertThatThrownBy(() -> jdbc.update("UPDATE call_study_program_mentor SET slots = 1 WHERE mentor_id = 1"))
                .hasStackTraceContaining("mentor places cannot be reduced below the number already occupied");

        // Cutting to exactly what is taken is fine — it just closes the mentor to new ones.
        mentors.accredit(CSP, BILJANA, 2);
        assertThat(mentors.accreditedFor(CSP).get(0).free()).isZero();
    }

    @Test
    void a_capacity_lock_requires_an_existing_call() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO call_admission_capacity_lock (call_id) VALUES (999)"))
                .hasStackTraceContaining("call_admission_capacity_lock_call_fk");
    }

    @Test
    void upgrading_normalizes_quotas_and_lets_existing_reservations_progress() {
        jdbc.execute("CREATE DATABASE mentor_quota_upgrade");
        String url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/mentor_quota_upgrade");
        var legacy = new JdbcTemplate(new DriverManagerDataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword()));
        var flyway = Flyway.configure().dataSource(legacy.getDataSource()).locations("classpath:db/migration");
        flyway.target("64").load().migrate();
        legacy.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (641,'T64a','Прва','First',3,180), (642,'T64b','Втора','Second',3,180);
            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline, final_list_date,
                              enrollment_deadline, selection_criteria)
            VALUES (641,'2098/2099','Конкурс','Call','PUBLISHED', DATE '2098-03-01', DATE '2098-10-01',
                    TIMESTAMPTZ '2098-04-30 23:59+02', TIMESTAMPTZ '2098-05-15 12:00+02',
                    TIMESTAMPTZ '2098-05-25 23:59+02', TIMESTAMPTZ '2098-06-10 12:00+02',
                    TIMESTAMPTZ '2098-09-15 23:59+02','Просек.');
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (6411,641,641,5,60000,300,360,8.00,'B2'), (6412,641,642,5,60000,300,360,8.00,'B2');
            INSERT INTO professor (id, first_name, last_name, email) VALUES (964,'Ментор','Тест','m64@e.mk');
            INSERT INTO mentor (id, professor_id) VALUES (964,964);
            INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots)
            VALUES (6411,964,1), (6412,964,2);
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            SELECT 640 + g, 'Cand' || g, 'T64', 'c64-' || g || '@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '64' || g
              FROM generate_series(1, 3) g;
            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status,
                                     submitted_at, proposed_mentor_id)
            VALUES (6401,641,6411,'T64-1','RANKED', TIMESTAMPTZ '2098-04-20 10:00+02',964),
                   (6402,642,6412,'T64-2','RANKED', TIMESTAMPTZ '2098-04-20 10:00+02',964);
            INSERT INTO mentor_consent (application_id, mentor_id, stage, granted)
            VALUES (6401,964,'INITIAL',TRUE), (6402,964,'INITIAL',TRUE);
            SET LOCAL app.actor_role = 'SP_COUNCIL';
            SET LOCAL app.actor_user = 'fixture-council';
            UPDATE application SET status = 'PRELIMINARY_ACCEPTED' WHERE id = 6401;
            UPDATE application SET status = 'PRELIMINARY_ACCEPTED' WHERE id = 6402;
            """);
        flyway.target("65").load().migrate();
        assertThat(legacy.queryForList("""
                SELECT slots FROM call_study_program_mentor WHERE mentor_id = 964 ORDER BY call_study_program_id
                """, Integer.class)).containsExactly(1, 1);
        legacy.execute("""
            SET LOCAL app.actor_role = 'DOCTORAL_BOARD';
            SET LOCAL app.actor_user = 'fixture-board';
            UPDATE application SET status = 'FINAL_ACCEPTED' WHERE id IN (6401,6402);
            """);
        legacy.execute("""
            INSERT INTO study_contract (id, application_id, contract_number) VALUES (1,6401,'C-2098-0001');
            INSERT INTO app_user (username, password_hash, full_name, email, role, active)
            VALUES ('dekan','x','Декан','dekan@test.mk','DEAN',TRUE);
            INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by)
            VALUES (1,'STUDENT','c64-1'), (1,'HEAD','rakovoditel'), (1,'DEAN','dekan');
            """);
        assertThatThrownBy(() -> legacy.execute("""
                SET LOCAL app.actor_role = 'CANDIDATE';
                SET LOCAL app.actor_user = 'c64-1';
                UPDATE application SET status = 'ENROLLED' WHERE id = 6401;
                """)).hasStackTraceContaining("enrollment requires the mentor's final consent");
        legacy.execute("""
            INSERT INTO mentor_consent (application_id, mentor_id, stage, granted) VALUES (6401,964,'FINAL',TRUE);
            SET LOCAL app.actor_role = 'CANDIDATE';
            SET LOCAL app.actor_user = 'c64-1';
            UPDATE application SET status = 'ENROLLED' WHERE id = 6401;
            INSERT INTO doctoral_student (application_id, matriculation_number) VALUES (6401,'M-2098-0001');
            """);
        assertThat(legacy.queryForObject("SELECT status FROM application WHERE id = 6401", String.class))
                .isEqualTo("ENROLLED");
        assertThat(legacy.queryForObject("SELECT mentor_places_taken(6412, 964, NULL)", Integer.class)).isEqualTo(2);
        assertThatThrownBy(() -> legacy.update("""
                INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status,
                                         submitted_at, proposed_mentor_id)
                VALUES (6403,643,6412,'T64-3','FINAL_ACCEPTED', TIMESTAMPTZ '2098-04-20 10:00+02',964)
                """)).hasStackTraceContaining("mentor 964 capacity exceeded");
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
        // It takes no place, but it still blocks withdrawal (Art. 46, V47): see
        // aMentorProposedByAPendingApplicationCannotBeWithdrawn.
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

    // ── Art. 46: the mentor list grows only within the рок за пријавување (RC.12) ──────────

    private static final long CLOSED_CSP = 2L;   // a конкурс whose рок за пријавување has passed

    @Test
    void aMentorCannotBeAddedOnceTheApplicationPeriodIsOver() {
        // Art. 46(2): new mentors and freed places are added „во рамките на роковите за
        // пријавување“. After that, candidates have chosen against the list as it stood.
        assertThatThrownBy(() -> mentors.accredit(CLOSED_CSP, BILJANA, 3))
                .hasMessage("mentor.error.listClosed");
        // call_study_program_mentor_window_tg: not by hand either
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (2, 1, 3)"))
                .hasStackTraceContaining("чл. 46");
    }

    @Test
    void afterThePeriodPlacesMayShrinkButNotGrow() {
        jdbc.execute("""
                SET app.admin_override = 'true';
                INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (2, 1, 3);
                RESET app.admin_override;
                """);

        assertThatThrownBy(() -> mentors.accredit(CLOSED_CSP, BILJANA, 5))
                .hasMessage("mentor.error.listClosed");
        mentors.accredit(CLOSED_CSP, BILJANA, 2);
        assertThat(mentors.accreditedFor(CLOSED_CSP).get(0).slots()).isEqualTo(2);
    }

    @Test
    void aMentorProposedByAPendingApplicationCannotBeWithdrawn() {
        // The candidate proposed this mentor (Art. 31) and is still in the procedure; taking
        // the mentor off the list would leave them proposing someone who is not on it.
        mentors.accredit(CSP, BILJANA, 3);
        jdbc.update("""
            INSERT INTO application (id, candidate_id, call_study_program_id, application_code,
                                     status, submitted_at, proposed_mentor_id)
            VALUES (1, 1, 1, 'INF-0001', 'SUBMITTED', TIMESTAMPTZ '2026-04-20 10:00+02', 1)
            """);

        assertThatThrownBy(() -> mentors.withdrawAccreditation(CSP, BILJANA))
                .hasMessage("mentor.error.proposedByPending");
        // call_study_program_mentor_withdrawal_tg
        assertThatThrownBy(() -> jdbc.update(
                "DELETE FROM call_study_program_mentor WHERE call_study_program_id = 1 AND mentor_id = 1"))
                .hasStackTraceContaining("чл. 46");
    }

    // ── Art. 8: the Стручен совет confirms the list (RC.12) ───────────────────────────────

    @Test
    void theBoardConfirmsTheListAndAChangeBeforePublicationUndoesIt() {
        jdbc.update("INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (3, 1, 3)");

        mentors.confirmMentorList(3L, "strucen");
        assertThat(confirmedBy(3L)).isEqualTo("strucen");
        // csp_mentor_list_confirmed_ck: a confirmation names who gave it
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE call_study_program SET mentor_list_confirmed_by = NULL WHERE id = 3"))
                .hasStackTraceContaining("csp_mentor_list_confirmed_ck");

        // call_study_program_mentor_confirmation_tg: the board confirmed a different list
        mentors.accredit(3L, GORAN, 2);
        assertThat(confirmedBy(3L)).isNull();
    }

    private String confirmedBy(long cspId) {
        return jdbc.queryForObject(
                "SELECT mentor_list_confirmed_by FROM call_study_program WHERE id = ?", String.class, cspId);
    }
}
