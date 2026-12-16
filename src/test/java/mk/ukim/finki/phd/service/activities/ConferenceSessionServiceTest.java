package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.enumerations.ActivityEventStatus;
import mk.ukim.finki.phd.model.enumerations.ActivitySubmissionStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;

import static mk.ukim.finki.phd.model.enumerations.ActivitySubmissionStatus.NOT_PASSED;
import static mk.ukim.finki.phd.model.enumerations.ActivitySubmissionStatus.PASSED;
import static mk.ukim.finki.phd.model.enumerations.ActorRole.COORDINATOR;
import static mk.ukim.finki.phd.model.enumerations.ActorRole.DOCTORAL_BOARD;
import static mk.ukim.finki.phd.model.enumerations.ActorRole.MENTOR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A42.5 through the real guards (V78). A published КОНФ-1 of INF on its day: Марко (mentor Ана)
 * is first on the agenda, Ива (mentor Борис) second. Each has an approved commission of their
 * mentor, the coordinator and Стручен, the school's representative. Вера is a mentor on neither,
 * koord2 coordinates another programme: the conference is shared (V79), so koord2 organises it too,
 * but neither sits on these commissions nor reads these INF students' записници.
 */
@SpringBootTest
@Testcontainers
class ConferenceSessionServiceTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) throws Exception {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
        String dir = Files.createTempDirectory("session-docs").toString();
        r.add("phd.documents.dir", () -> dir);
    }

    @Autowired ConferenceSessionService service;
    @Autowired ActivitySubmissionService submissions;
    @Autowired ActivityEventService events;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    long event;
    long marko;
    long iva;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE conference_outcome_change, conference_outcome_signature, conference_outcome,
                     commission_status_change, commission_member, commission,
                     activity_submission_document, activity_submission_status_change, activity_submission,
                     activity_event_status_change, activity_event, doctoral_student, application_status_change,
                     application, app_user_study_program, app_user, candidate, call_study_program, call,
                     study_program, mentor, professor RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
                (1, 'INF', 'Информатика', 'Informatics', 3, 180),
                (2, 'SE', 'Софтверско инженерство', 'Software Engineering', 3, 180);
            INSERT INTO professor (id, first_name, last_name, email, title) VALUES
                (1, 'Ана', 'А', 'a@finki.mk', 'проф. д-р'), (2, 'Борис', 'Б', 'b@finki.mk', 'проф. д-р'),
                (3, 'Вера', 'В', 'v@finki.mk', 'проф. д-р');
            INSERT INTO mentor (id, professor_id) VALUES (1, 1), (2, 2), (3, 3);
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, active) VALUES
                (10, 'koordinator', 'x', 'Координатор', 'k@e.mk', 'COORDINATOR', TRUE),
                (12, 'koord2', 'x', 'Друг координатор', 'k2@e.mk', 'COORDINATOR', TRUE),
                (30, 'strucen', 'x', 'Стручен', 'st@e.mk', 'DOCTORAL_BOARD', TRUE);
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, mentor_id, active) VALUES
                (20, 'ana', 'x', 'Ана А', 'a@e.mk', 'MENTOR', 1, TRUE),
                (21, 'boris', 'x', 'Борис Б', 'b@e.mk', 'MENTOR', 2, TRUE),
                (22, 'vera', 'x', 'Вера В', 'v@e.mk', 'MENTOR', 3, TRUE);
            INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by) VALUES (10, 1, 'test'), (12, 2, 'test');
            """);
        // Enrolled earlier: the admission gates are not under test.
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.execute("""
            INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on, submission_deadline,
                              preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
            VALUES (1, '2097/2098', 'Конкурс', 'Call', 'DRAFT', DATE '2097-10-01', TIMESTAMPTZ '2097-04-30 21:59Z',
                    TIMESTAMPTZ '2097-05-15 10:00Z', TIMESTAMPTZ '2097-05-25 21:59Z', TIMESTAMPTZ '2097-06-10 10:00Z',
                    TIMESTAMPTZ '2097-09-15 21:59Z');
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1, 1, 1, 10, 60000, 300, 360, 8.00, 'B2');
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1, 'Марко', 'Николов', 'm@e.mk', DATE '1997-09-03', 'MK', 'NATIONAL_ID', '1'),
                   (2, 'Ива', 'Ивановска', 'i@e.mk', DATE '1996-02-03', 'MK', 'NATIONAL_ID', '2');
            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at,
                                     proposed_mentor_id)
            VALUES (1, 1, 1, 'INF-1', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00Z', 1),
                   (2, 2, 1, 'INF-2', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00Z', 2);
            INSERT INTO doctoral_student (id, application_id, matriculation_number, current_semester) VALUES (1, 1, 'M-1', 2), (2, 2, 'M-2', 2);
            """);
        });
        jdbc.execute("""
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, candidate_id, active) VALUES
                (1, 'marko', 'x', 'Марко', 'm@e.mk', 'CANDIDATE', 1, TRUE),
                (2, 'iva', 'x', 'Ива', 'i@e.mk', 'CANDIDATE', 2, TRUE);
            """);

        event = openKonf1("2098/2099");
        marko = submitted(1, "marko");
        iva = submitted(2, "iva");
        as("COORDINATOR", "koordinator", "UPDATE activity_submission SET status = 'ACCEPTED', agenda_position = 1 WHERE id = " + marko);
        as("COORDINATOR", "koordinator", "UPDATE activity_submission SET status = 'ACCEPTED', agenda_position = 2 WHERE id = " + iva);
        as("COORDINATOR", "koordinator", "UPDATE activity_event SET status = 'CLOSED' WHERE id = " + event);
        as("COORDINATOR", "koordinator", "UPDATE activity_event SET status = 'SCHEDULED', held_on = TIMESTAMPTZ "
                + "'2098-04-01 08:00Z', venue = 'ФИНКИ', school_representative_id = 30 WHERE id = " + event);
        assemble(marko, 20);
        assemble(iva, 21);
        as("COORDINATOR", "koordinator", "UPDATE activity_event SET status = 'PUBLISHED' WHERE id = " + event);
        // The day of the conference.
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.update("UPDATE activity_event SET held_on = now() - interval '1 hour' WHERE id = ?", event);
        });
    }

    private long openKonf1(String year) {
        long id = jdbc.queryForObject("""
            INSERT INTO activity_event (definition_id, academic_year, submission_deadline)
            SELECT id, ?, TIMESTAMPTZ '2098-03-01 22:59Z' FROM activity_definition
             WHERE code = 'КОНФ-1'
            RETURNING id""", Long.class, year);
        as("COORDINATOR", "koordinator", "UPDATE activity_event SET status = 'OPEN' WHERE id = " + id);
        return id;
    }

    private long submitted(long student, String user) {
        long id = jdbc.queryForObject("""
            INSERT INTO activity_submission (doctoral_student_id, event_id, title) VALUES (?, ?, 'Преглед') RETURNING id""",
                Long.class, student, event);
        as("CANDIDATE", user, "UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = " + id);
        return id;
    }

    /** The conference commission: the mentor, the coordinator and the school's representative (V77). */
    private void assemble(long submission, long mentorUser) {
        as("COORDINATOR", "koordinator", "INSERT INTO commission (submission_id) VALUES (" + submission + ")");
        as("COORDINATOR", "koordinator", """
            INSERT INTO commission_member (commission_id, app_user_id)
            SELECT c.id, u FROM commission c, unnest(ARRAY[%d, 10, 30]) AS u WHERE c.submission_id = %d"""
                .formatted(mentorUser, submission));
        as("COORDINATOR", "koordinator", "UPDATE commission SET status = 'APPROVED' WHERE submission_id = " + submission);
    }

    private void as(String role, String user, String sql) {
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL app.actor_role = '" + role + "'");
            jdbc.execute("SET LOCAL app.actor_user = '" + user + "'");
            jdbc.execute(sql);
        });
    }

    private String status(long submission) {
        return jdbc.queryForObject("SELECT status FROM activity_submission WHERE id = ?", String.class, submission);
    }

    /** The record's current version, as the session screen would have read it. */
    private int version(long submission) {
        return jdbc.queryForObject("SELECT version FROM conference_outcome WHERE submission_id = ?", Integer.class, submission);
    }

    private void signAll(long submission, String mentor) {
        int v = version(submission);
        service.sign(event, submission, v, MENTOR, mentor);
        service.sign(event, submission, v, COORDINATOR, "koordinator");
        service.sign(event, submission, v, DOCTORAL_BOARD, "strucen");
    }

    private void replica(String sql, Object... args) {
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.update(sql, args);
        });
    }

    // ---- reads -------------------------------------------------------------------------

    @Test
    void the_board_member_and_the_organiser_see_the_whole_agenda_a_mentor_only_their_own_candidate() {
        assertThat(service.sessions(DOCTORAL_BOARD, "strucen")).extracting(ConferenceSessionService.SessionRow::eventId)
                .containsExactly(event);
        assertThat(service.session(event, DOCTORAL_BOARD, "strucen").agenda())
                .allMatch(ConferenceSessionService.AgendaItem::detailVisible);
        var organiser = service.session(event, COORDINATOR, "koordinator");
        assertThat(organiser.organiser()).isTrue();
        assertThat(organiser.open()).isTrue();

        var ana = service.session(event, MENTOR, "ana");
        assertThat(ana.agenda()).extracting(ConferenceSessionService.AgendaItem::position).containsExactly((short) 1, (short) 2);
        assertThat(ana.agenda().get(0).detailVisible()).isTrue();
        assertThat(ana.agenda().get(0).recordable()).containsExactly("PASSED", "NOT_PASSED");
        assertThat(ana.agenda().get(0).version()).as("nothing recorded yet").isNull();
        assertThat(ana.agenda().get(1).detailVisible()).as("Ива's commission is not Ана's").isFalse();
        assertThat(ana.agenda().get(1).members()).isEmpty();
        assertThat(ana.mayMarkHeld()).isFalse();
    }

    @Test
    void nobody_outside_the_commissions_and_the_organisers_opens_the_session() {
        assertThat(service.sessions(MENTOR, "vera")).isEmpty();
        assertThatThrownBy(() -> service.session(event, MENTOR, "vera")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.session(event, ActorRole.CANDIDATE, "marko")).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void the_conference_is_shared_so_another_programme_s_coordinator_organises_its_session() {
        assertThat(service.sessions(COORDINATOR, "koord2")).extracting(r -> r.eventId()).containsExactly(event);
        assertThat(service.session(event, COORDINATOR, "koord2").organiser()).isTrue();
    }

    // ---- writes ------------------------------------------------------------------------

    @Test
    void only_a_member_of_the_candidates_commission_records_and_signs() {
        assertThatThrownBy(() -> service.record(event, iva, PASSED, null, null, MENTOR, "ana"))
                .as("Ана is not on Ива's commission").isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.record(event, marko, PASSED, null, null, MENTOR, "vera"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.record(event, marko, PASSED, null, null, COORDINATOR, "koord2"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.record(event, marko, PASSED, null, null, ActorRole.CANDIDATE, "marko"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.record(event, marko, ActivitySubmissionStatus.REVIEWED, null, null, MENTOR, "ana"))
                .hasMessage("session.error.outcome");
        assertThatThrownBy(() -> service.sign(event, marko, 1, MENTOR, "ana")).hasMessage("session.error.noOutcome");

        service.record(event, marko, PASSED, "  Добра презентација.  ", null, MENTOR, "ana");
        assertThatThrownBy(() -> service.sign(event, marko, 1, MENTOR, "boris")).isInstanceOf(AccessDeniedException.class);

        var row = service.session(event, MENTOR, "ana").agenda().get(0);
        assertThat(row.outcome()).isEqualTo("PASSED");
        assertThat(row.note()).isEqualTo("Добра презентација.");
        assertThat(row.recordedBy()).isEqualTo("Ана А");
        assertThat(row.version()).isEqualTo(1);
        assertThat(row.maySign()).isTrue();
    }

    @Test
    void three_signatures_make_the_outcome_final_and_a_change_before_that_clears_them() {
        service.record(event, marko, PASSED, null, null, COORDINATOR, "koordinator");
        service.sign(event, marko, 1, MENTOR, "ana");
        service.sign(event, marko, 1, DOCTORAL_BOARD, "strucen");
        assertThatThrownBy(() -> service.sign(event, marko, 1, MENTOR, "ana")).hasMessage("session.error.alreadySigned");

        service.record(event, marko, NOT_PASSED, "Не се појави.", 1, MENTOR, "ana");
        assertThat(version(marko)).isEqualTo(2);
        assertThat(service.session(event, COORDINATOR, "koordinator").agenda().get(0).members())
                .noneMatch(ConferenceSessionService.Signer::signed);
        assertThat(status(marko)).isEqualTo("ACCEPTED");

        signAll(marko, "ana");
        assertThat(status(marko)).isEqualTo("NOT_PASSED");
        assertThatThrownBy(() -> service.record(event, marko, PASSED, null, 2, MENTOR, "ana"))
                .hasMessage("session.refusal.NOT_ON_AGENDA");
    }

    /** L1: the note is part of the signed record, so changing only the note clears the signatures too. */
    @Test
    void a_note_only_change_is_a_new_version_and_clears_the_signatures() {
        service.record(event, marko, PASSED, "Добра.", null, MENTOR, "ana");
        service.sign(event, marko, 1, MENTOR, "ana");
        service.sign(event, marko, 1, COORDINATOR, "koordinator");

        service.record(event, marko, PASSED, "Многу добра.", 1, MENTOR, "ana");
        assertThat(version(marko)).isEqualTo(2);
        assertThat(service.session(event, MENTOR, "ana").agenda().get(0).members())
                .noneMatch(ConferenceSessionService.Signer::signed);
        assertThat(service.minutes(marko, COORDINATOR, "koordinator").history()).extracting(h -> h.getAction())
                .containsExactlyInAnyOrder("RECORDED", "SIGNED", "SIGNED", "CHANGED", "UNSIGNED", "UNSIGNED");

        // The same note again, differing only in surrounding spaces, changes nothing.
        service.record(event, marko, PASSED, "  Многу добра. ", 2, MENTOR, "ana");
        assertThat(version(marko)).isEqualTo(2);
    }

    /** H1: a member acts on the version they read; a record changed meanwhile is refused, not overwritten. */
    @Test
    void a_stale_version_is_refused_for_recording_and_for_signing() {
        assertThatThrownBy(() -> service.record(event, marko, PASSED, null, 1, MENTOR, "ana"))
                .as("expects a record that does not exist").hasMessage("session.error.stale");
        service.record(event, marko, PASSED, null, null, MENTOR, "ana");
        assertThatThrownBy(() -> service.record(event, marko, NOT_PASSED, null, null, COORDINATOR, "koordinator"))
                .as("a second first record").hasMessage("session.error.stale");

        // Стручен read version 1; Ана changes it meanwhile.
        int read = version(marko);
        service.record(event, marko, NOT_PASSED, null, read, MENTOR, "ana");
        assertThatThrownBy(() -> service.sign(event, marko, read, DOCTORAL_BOARD, "strucen")).hasMessage("session.error.stale");
        assertThatThrownBy(() -> service.record(event, marko, PASSED, null, read, COORDINATOR, "koordinator"))
                .hasMessage("session.error.stale");
        assertThat(jdbc.queryForObject("SELECT outcome FROM conference_outcome WHERE submission_id = ?", String.class, marko))
                .isEqualTo("NOT_PASSED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM conference_outcome_signature", Integer.class)).isZero();
    }

    @Test
    void the_conference_is_held_once_the_agenda_is_done_and_only_by_its_organiser() {
        service.record(event, marko, PASSED, null, null, MENTOR, "ana");
        assertThatThrownBy(() -> service.markHeld(event, COORDINATOR, "koordinator"))
                .hasMessage("constraint.activity_event_agenda_done_tg");
        service.record(event, iva, NOT_PASSED, null, null, MENTOR, "boris");
        assertThatThrownBy(() -> service.markHeld(event, MENTOR, "ana")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.markHeld(event, COORDINATOR, "nobody")).isInstanceOf(AccessDeniedException.class);

        service.markHeld(event, COORDINATOR, "koordinator");
        assertThat(jdbc.queryForObject("SELECT status FROM activity_event WHERE id = ?", String.class, event)).isEqualTo("HELD");
        // The records are completed after the session.
        signAll(marko, "ana");
        assertThat(status(marko)).isEqualTo("PASSED");
    }

    /** M3 (provisional reading of diagram A.2): recording closes at → HELD; signing goes on until ARCHIVED. */
    @Test
    void once_held_an_outcome_is_signed_but_no_longer_recorded_or_changed() {
        service.record(event, marko, PASSED, null, null, MENTOR, "ana");
        service.record(event, iva, NOT_PASSED, null, null, MENTOR, "boris");
        service.markHeld(event, COORDINATOR, "koordinator");

        assertThatThrownBy(() -> service.record(event, marko, NOT_PASSED, null, 1, MENTOR, "ana"))
                .hasMessage("session.refusal.SESSION_CLOSED");
        var row = service.session(event, MENTOR, "ana").agenda().get(0);
        assertThat(row.recordable()).isEmpty();
        assertThat(row.maySign()).isTrue();
        signAll(marko, "ana");
        assertThat(status(marko)).isEqualTo("PASSED");
    }

    /** M3: before its scheduled hour the conference records nothing. */
    @Test
    void nothing_is_recorded_before_the_conference_begins() {
        replica("UPDATE activity_event SET held_on = now() + interval '1 day' WHERE id = ?", event);
        assertThatThrownBy(() -> service.record(event, marko, PASSED, null, null, MENTOR, "ana"))
                .hasMessage("session.refusal.SESSION_CLOSED");
        assertThat(service.session(event, MENTOR, "ana").agenda().get(0).recordable()).isEmpty();
    }

    /** L5: an ACCEPTED candidate without an agenda position is listed last and still evaluated. */
    @Test
    void an_accepted_candidate_without_a_position_is_listed_last_and_still_blocks_held() {
        replica("UPDATE activity_submission SET agenda_position = NULL WHERE id = ?", iva);
        var agenda = service.session(event, COORDINATOR, "koordinator").agenda();
        assertThat(agenda).extracting(ConferenceSessionService.AgendaItem::submissionId).containsExactly(marko, iva);
        assertThat(agenda.get(1).position()).isNull();
        assertThat(service.session(event, MENTOR, "boris").agenda().get(1).recordable()).containsExactly("PASSED", "NOT_PASSED");

        service.record(event, marko, PASSED, null, null, MENTOR, "ana");
        assertThatThrownBy(() -> service.markHeld(event, COORDINATOR, "koordinator"))
                .hasMessage("constraint.activity_event_agenda_done_tg");
        service.record(event, iva, PASSED, null, null, MENTOR, "boris");
        signAll(iva, "boris");
        assertThat(status(iva)).isEqualTo("PASSED");
        service.markHeld(event, COORDINATOR, "koordinator");
    }

    /** L6: the lifecycle screen asks the same gates as the triggers. */
    @Test
    void the_lifecycle_screen_names_the_gate_of_a_step_that_would_be_refused() {
        assertThat(events.detail(event, COORDINATOR, "koordinator").gates())
                .containsEntry(ActivityEventStatus.HELD, "activity_event_agenda_done_tg");
        service.record(event, marko, PASSED, null, null, MENTOR, "ana");
        service.record(event, iva, NOT_PASSED, null, null, MENTOR, "boris");
        assertThat(events.detail(event, COORDINATOR, "koordinator").gates()).doesNotContainKey(ActivityEventStatus.HELD);

        service.markHeld(event, COORDINATOR, "koordinator");
        var held = events.detail(event, COORDINATOR, "koordinator");
        assertThat(held.nextStatuses()).contains(ActivityEventStatus.ARCHIVED);
        assertThat(held.gates()).containsEntry(ActivityEventStatus.ARCHIVED, "activity_event_minutes_signed_tg");
        signAll(marko, "ana");
        signAll(iva, "boris");
        assertThat(events.detail(event, COORDINATOR, "koordinator").gates()).isEmpty();
    }

    // ---- A42.5c: the записник ----------------------------------------------------------

    @Test
    void the_minutes_show_what_is_persisted_to_whoever_may_read_them() {
        service.record(event, marko, PASSED, null, null, MENTOR, "ana");
        service.sign(event, marko, 1, MENTOR, "ana");
        var draft = service.minutes(marko, COORDINATOR, "koordinator");
        assertThat(draft.finalised()).isFalse();
        assertThat(draft.audit()).isTrue();
        assertThat(draft.members()).filteredOn(ConferenceSessionService.Signer::signed).hasSize(1);

        service.sign(event, marko, 1, COORDINATOR, "koordinator");
        service.sign(event, marko, 1, DOCTORAL_BOARD, "strucen");
        var m = service.minutes(marko, COORDINATOR, "koordinator");
        assertThat(m.outcome()).isEqualTo("PASSED");
        assertThat(m.finalised()).isTrue();
        assertThat(m.finalisedAt()).isNotNull();
        assertThat(m.ects()).isEqualByComparingTo(new BigDecimal("4"));
        assertThat(m.matriculationNumber()).isEqualTo("M-1");
        assertThat(m.members()).extracting(ConferenceSessionService.Signer::seat)
                .containsExactlyInAnyOrder("MENTOR", "HEAD", "SCHOOL");
        assertThat(m.members()).allMatch(ConferenceSessionService.Signer::signed);
        assertThat(m.history()).extracting(h -> h.getAction()).containsExactly("RECORDED", "SIGNED", "SIGNED", "SIGNED");

        assertThat(service.minutes(marko, DOCTORAL_BOARD, "strucen").outcome()).isEqualTo("PASSED");
        assertThatThrownBy(() -> service.minutes(marko, ActorRole.CANDIDATE, "iva")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.minutes(marko, MENTOR, "boris")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.minutes(marko, COORDINATOR, "koord2")).isInstanceOf(AccessDeniedException.class);
    }

    /** M1: the student reads their own записник once it is final, without the commission's internal history. */
    @Test
    void the_student_reads_only_their_own_final_minutes_without_the_history() {
        service.record(event, marko, PASSED, null, null, MENTOR, "ana");
        service.sign(event, marko, 1, MENTOR, "ana");
        assertThatThrownBy(() -> service.minutes(marko, ActorRole.CANDIDATE, "marko"))
                .as("a draft may still change").isInstanceOf(AccessDeniedException.class);

        service.sign(event, marko, 1, COORDINATOR, "koordinator");
        service.sign(event, marko, 1, DOCTORAL_BOARD, "strucen");
        var mine = service.minutes(marko, ActorRole.CANDIDATE, "marko");
        assertThat(mine.finalised()).isTrue();
        assertThat(mine.outcome()).isEqualTo("PASSED");
        assertThat(mine.audit()).isFalse();
        assertThat(mine.history()).isEmpty();
        assertThatThrownBy(() -> service.minutes(marko, ActorRole.CANDIDATE, "iva")).isInstanceOf(AccessDeniedException.class);
    }

    /** M2: a signature keeps the name, role and seat it was given; later account changes do not rewrite it. */
    @Test
    void a_signature_keeps_the_name_and_seat_it_was_signed_with() {
        service.record(event, marko, PASSED, null, null, MENTOR, "ana");
        signAll(marko, "ana");
        jdbc.update("UPDATE app_user SET full_name = 'Ана Преименувана' WHERE id = 20");
        jdbc.update("UPDATE app_user SET full_name = 'Стручен Преименуван' WHERE id = 30");

        var m = service.minutes(marko, COORDINATOR, "koordinator");
        assertThat(m.members()).extracting(ConferenceSessionService.Signer::fullName)
                .containsExactlyInAnyOrder("Ана А", "Координатор", "Стручен");
        assertThat(m.members()).extracting(ConferenceSessionService.Signer::role)
                .containsExactlyInAnyOrder("MENTOR", "COORDINATOR", "DOCTORAL_BOARD");
        assertThat(m.members()).extracting(ConferenceSessionService.Signer::seat)
                .containsExactlyInAnyOrder("MENTOR", "HEAD", "SCHOOL");

        // An unsigned member is shown as they are now.
        service.record(event, iva, PASSED, null, null, MENTOR, "boris");
        assertThat(service.minutes(iva, COORDINATOR, "koordinator").members())
                .extracting(ConferenceSessionService.Signer::fullName).contains("Стручен Преименуван");
    }

    // ---- A42.5d: the retake ------------------------------------------------------------

    @Test
    void a_not_passed_student_applies_to_a_later_event_and_a_passed_one_cannot() {
        service.record(event, marko, PASSED, null, null, MENTOR, "ana");
        signAll(marko, "ana");
        service.record(event, iva, NOT_PASSED, null, null, MENTOR, "boris");
        signAll(iva, "boris");

        var ivaBefore = submissions.forStudent("iva").orElseThrow().obligations().get(0);
        assertThat(ivaBefore.definition().getCode()).isEqualTo("КОНФ-1");
        assertThat(ivaBefore.retake()).isTrue();
        assertThat(ivaBefore.mayApply()).isTrue();

        long later = openKonf1("2099/2100");
        long retake = submissions.startDraft(later, "Втор обид", "iva");
        var ivaAfter = submissions.forStudent("iva").orElseThrow().obligations().get(0);
        assertThat(ivaAfter.current().getId()).isEqualTo(retake);
        assertThat(ivaAfter.earlier()).extracting(s -> s.getId()).containsExactly(iva);
        assertThat(status(iva)).as("the earlier attempt is kept").isEqualTo("NOT_PASSED");
        submissions.submit(retake, "iva");
        assertThat(status(retake)).isEqualTo("SUBMITTED");
        assertThatThrownBy(() -> submissions.startDraft(later, "Трет", "iva"))
                .as("one attempt in play at a time").hasMessage("constraint.activity_submission_one_obligation_uq");

        assertThatThrownBy(() -> submissions.startDraft(later, "Уште еднаш", "marko"))
                .hasMessage("activities.my.error.alreadyPassed");
        assertThat(submissions.forStudent("marko").orElseThrow().ectsEarned()).isEqualByComparingTo(new BigDecimal("4"));
        assertThat(submissions.forStudent("iva").orElseThrow().ectsEarned()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    /** L3: a newer draft (written outside the screen) never hides a pass, nor its ECTS. */
    @Test
    void a_pass_stands_for_the_obligation_even_beside_a_newer_draft() {
        service.record(event, marko, PASSED, null, null, MENTOR, "ana");
        signAll(marko, "ana");
        long later = openKonf1("2099/2100");
        long draft = jdbc.queryForObject("""
            INSERT INTO activity_submission (doctoral_student_id, event_id, title) VALUES (1, ?, 'Нацрт') RETURNING id""",
                Long.class, later);

        var o = submissions.forStudent("marko").orElseThrow().obligations().get(0);
        assertThat(o.current().getId()).isEqualTo(marko);
        assertThat(o.earlier()).extracting(s -> s.getId()).containsExactly(draft);
        assertThat(o.passed()).isTrue();
        assertThat(o.retake()).isFalse();
        assertThat(submissions.forStudent("marko").orElseThrow().ectsEarned()).isEqualByComparingTo(new BigDecimal("4"));
    }

    /** L3: a withdrawn retake is still followed by a retake, judged on the whole history. */
    @Test
    void a_withdrawn_retake_leaves_the_next_application_a_retake() {
        service.record(event, iva, NOT_PASSED, null, null, MENTOR, "boris");
        signAll(iva, "boris");
        long later = openKonf1("2099/2100");
        long retake = submissions.startDraft(later, "Втор обид", "iva");
        submissions.submit(retake, "iva");
        submissions.withdraw(retake, "iva");
        assertThat(status(retake)).isEqualTo("WITHDRAWN");

        var o = submissions.forStudent("iva").orElseThrow().obligations().get(0);
        assertThat(o.current().getId()).isEqualTo(retake);
        assertThat(o.mayApply()).isTrue();
        assertThat(o.retake()).isTrue();
    }

    // ---- H1: two connections at once (READ COMMITTED) ----------------------------------
    //
    // Each race holds connection A's transaction open, starts B's statement on another thread,
    // proves from pg_stat_activity that B is waiting on a lock (so the race really overlapped),
    // then commits A and checks what B and the data end up with. The statements are the ones
    // the service issues (record: UPDATE ... WHERE version = ?, sign: INSERT with the version read).

    @Autowired DataSource dataSource;

    private final ExecutorService pool = Executors.newSingleThreadExecutor();

    @AfterEach
    void stopPool() {
        pool.shutdownNow();
    }

    /** A connection in an open transaction acting as the given member (V78 reads the actor GUCs). */
    private Connection actingAs(String role, String user) throws SQLException {
        Connection c = dataSource.getConnection();
        c.setAutoCommit(false);
        try (PreparedStatement st = c.prepareStatement(
                "SELECT set_config('app.actor_role', ?, true), set_config('app.actor_user', ?, true), "
                        + "set_config('app.transition_note', '', true)")) {
            st.setString(1, role);
            st.setString(2, user);
            st.executeQuery().close();
        }
        return c;
    }

    private static int pid(Connection c) throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT pg_backend_pid()")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static void sign(Connection c, long submission, long user, int version, String role) throws SQLException {
        try (PreparedStatement st = c.prepareStatement("""
                INSERT INTO conference_outcome_signature (outcome_id, app_user_id, outcome_version, signed_role)
                SELECT id, ?, ?, ? FROM conference_outcome WHERE submission_id = ?""")) {
            st.setLong(1, user);
            st.setInt(2, version);
            st.setString(3, role);
            st.setLong(4, submission);
            st.executeUpdate();
        }
    }

    private static int change(Connection c, long submission, String outcome, int version) throws SQLException {
        try (PreparedStatement st = c.prepareStatement(
                "UPDATE conference_outcome SET outcome = ? WHERE submission_id = ? AND version = ?")) {
            st.setString(1, outcome);
            st.setLong(2, submission);
            st.setInt(3, version);
            return st.executeUpdate();
        }
    }

    private void awaitLockWait(int pid) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            Integer waiting = jdbc.queryForObject(
                    "SELECT count(*) FROM pg_stat_activity WHERE pid = ? AND wait_event_type = 'Lock'", Integer.class, pid);
            if (waiting != null && waiting > 0) return;
            Thread.sleep(20);
        }
        throw new AssertionError("the second transaction never waited on a lock: the race did not overlap");
    }

    /** Every final submission matches its record, signed by all three on its current version; none is stuck. */
    private void consistent() {
        String signedNow = """
            (SELECT count(*) FROM conference_outcome_signature g
              WHERE g.outcome_id = o.id AND g.outcome_version = o.version AND g.signed_outcome = o.outcome)""";
        assertThat(jdbc.queryForObject("""
            SELECT count(*) FROM activity_submission s JOIN conference_outcome o ON o.submission_id = s.id
             WHERE s.status IN ('PASSED', 'NOT_PASSED') AND (s.status <> o.outcome OR %s <> 3)""".formatted(signedNow),
                Integer.class)).as("a final status the signed record does not support").isZero();
        assertThat(jdbc.queryForObject("""
            SELECT count(*) FROM activity_submission s JOIN conference_outcome o ON o.submission_id = s.id
             WHERE s.status = 'ACCEPTED' AND %s = 3""".formatted(signedNow),
                Integer.class)).as("a fully signed record left ACCEPTED").isZero();
        assertThat(jdbc.queryForObject("""
            SELECT count(*) FROM conference_outcome_signature g JOIN conference_outcome o ON o.id = g.outcome_id
             WHERE g.outcome_version <> o.version OR g.signed_outcome <> o.outcome""", Integer.class))
                .as("a signature of another version").isZero();
    }

    @Test
    void two_last_signatures_at_once_wait_for_each_other_and_finalise_once() throws Exception {
        service.record(event, marko, PASSED, null, null, MENTOR, "ana");
        service.sign(event, marko, 1, MENTOR, "ana");

        try (Connection a = actingAs("COORDINATOR", "koordinator"); Connection b = actingAs("DOCTORAL_BOARD", "strucen")) {
            sign(a, marko, 10, 1, "COORDINATOR");
            int bPid = pid(b);
            Future<?> bSigns = pool.submit(() -> {
                sign(b, marko, 30, 1, "DOCTORAL_BOARD");
                return null;
            });
            awaitLockWait(bPid);
            a.commit();
            bSigns.get(10, TimeUnit.SECONDS);
            b.commit();
        }
        assertThat(status(marko)).isEqualTo("PASSED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM conference_outcome_signature", Integer.class)).isEqualTo(3);
        consistent();
    }

    @Test
    void a_signature_racing_a_change_is_refused_as_stale() throws Exception {
        service.record(event, marko, PASSED, null, null, MENTOR, "ana");
        service.sign(event, marko, 1, MENTOR, "ana");
        service.sign(event, marko, 1, COORDINATOR, "koordinator");

        try (Connection a = actingAs("MENTOR", "ana"); Connection b = actingAs("DOCTORAL_BOARD", "strucen")) {
            assertThat(change(a, marko, "NOT_PASSED", 1)).isEqualTo(1);
            int bPid = pid(b);
            Future<?> bSigns = pool.submit(() -> {
                sign(b, marko, 30, 1, "DOCTORAL_BOARD");
                return null;
            });
            awaitLockWait(bPid);
            a.commit();
            assertThatThrownBy(() -> bSigns.get(10, TimeUnit.SECONDS))
                    .hasRootCauseInstanceOf(SQLException.class)
                    .rootCause().hasMessageContaining("conference_signature_guard_tg");
            b.rollback();
        }
        assertThat(status(marko)).isEqualTo("ACCEPTED");
        assertThat(jdbc.queryForObject("SELECT outcome FROM conference_outcome WHERE submission_id = ?", String.class, marko))
                .isEqualTo("NOT_PASSED");
        assertThat(version(marko)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM conference_outcome_signature", Integer.class)).isZero();
        consistent();
    }

    @Test
    void a_change_racing_the_last_signature_is_refused_once_the_outcome_is_final() throws Exception {
        service.record(event, marko, PASSED, null, null, MENTOR, "ana");
        service.sign(event, marko, 1, MENTOR, "ana");
        service.sign(event, marko, 1, COORDINATOR, "koordinator");

        try (Connection a = actingAs("DOCTORAL_BOARD", "strucen"); Connection b = actingAs("MENTOR", "ana")) {
            sign(a, marko, 30, 1, "DOCTORAL_BOARD");
            int bPid = pid(b);
            Future<Integer> bChanges = pool.submit(() -> change(b, marko, "NOT_PASSED", 1));
            awaitLockWait(bPid);
            a.commit();
            assertThatThrownBy(() -> bChanges.get(10, TimeUnit.SECONDS)).hasRootCauseInstanceOf(SQLException.class);
            b.rollback();
        }
        assertThat(status(marko)).isEqualTo("PASSED");
        assertThat(jdbc.queryForObject("SELECT outcome FROM conference_outcome WHERE submission_id = ?", String.class, marko))
                .isEqualTo("PASSED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM conference_outcome_signature", Integer.class)).isEqualTo(3);
        consistent();
    }
}
