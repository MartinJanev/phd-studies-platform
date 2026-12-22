package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.enumerations.ActivityEventStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import mk.ukim.finki.phd.service.activities.ActivityEventService.StepInput;
import mk.ukim.finki.phd.service.activities.ActivityMailService.Delivery;
import mk.ukim.finki.phd.service.activities.ActivityMailService.MentorWithoutAccount;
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

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A42.8f, and the event OPEN mail of A42.8e. Programme INF (1) is k.inf's, KNI (2) is k.kni's.
 *
 * <pre>
 *   mentor 1 Active       account                students: Ana (INF)
 *   mentor 2 Missing      no account             students: Bojan (INF), Vera (KNI)
 *   mentor 3 Deactivated  account switched off   students: Goran (INF, on hold)
 *   mentor 4 Former       no account             students: Dana (INF, ended)
 *   mentor 5 Idle         no account             no students
 * </pre>
 * Every student has an account, named after them.
 */
@SpringBootTest
@Testcontainers
class ActivityMailServiceTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    private static final ActorRole COORDINATOR = ActorRole.COORDINATOR;

    @Autowired ActivityMailService service;
    @Autowired ActivityEventService events;
    @Autowired ActivityEventTransitionService transitions;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE notification_outbox, in_app_notice, doctoral_student_status_change, doctoral_student, application,
                     app_user, mentor, candidate, call_study_program, call, professor, study_program
                     RESTART IDENTITY CASCADE
            """);
        // Enrolled students are placed with triggers off: admission is not under test.
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Informatika','Informatics',3,180), (2,'KNI','KNI','CSE',3,180);
            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (1,'2024/2025','Call','Call','PUBLISHED',DATE '2024-03-01',DATE '2024-10-01',
                    TIMESTAMPTZ '2024-04-30 21:59Z',TIMESTAMPTZ '2024-05-15 10:00Z',
                    TIMESTAMPTZ '2024-05-25 21:59Z',TIMESTAMPTZ '2024-06-10 10:00Z',
                    TIMESTAMPTZ '2024-09-15 21:59Z','FINKI','Criteria');
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2'), (2,1,2,10,60000,300,360,8.00,'B2');
            INSERT INTO professor (id, first_name, last_name, email)
            VALUES (1,'A','Active','active@example.mk'), (2,'M','Missing','missing@example.mk'),
                   (3,'D','Deactivated','deactivated@example.mk'), (4,'F','Former','former@example.mk'),
                   (5,'I','Idle','idle@example.mk');
            INSERT INTO mentor (id, professor_id) VALUES (1,1), (2,2), (3,3), (4,4), (5,5);
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ana','A','ana@example.mk',DATE '1998-04-12','MK','NATIONAL_ID','120'),
                   (2,'Bojan','B','bojan@example.mk',DATE '1997-01-01','MK','NATIONAL_ID','130'),
                   (3,'Vera','V','vera@example.mk',DATE '1996-01-01','MK','NATIONAL_ID','140'),
                   (4,'Goran','G','goran@example.mk',DATE '1995-01-01','MK','NATIONAL_ID','150'),
                   (5,'Dana','D','dana@example.mk',DATE '1995-01-01','MK','NATIONAL_ID','160');
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, mentor_id, active)
            VALUES (1,'k.inf','x','K INF','k.inf@example.mk','COORDINATOR',NULL,TRUE),
                   (2,'k.kni','x','K KNI','k.kni@example.mk','COORDINATOR',NULL,TRUE),
                   (3,'m.active','x','A Active','active@example.mk','MENTOR',1,TRUE),
                   (4,'m.off','x','D Deactivated','deactivated@example.mk','MENTOR',3,FALSE);
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, candidate_id, active)
            VALUES (11,'ana','x','Ana A','ana@example.mk','CANDIDATE',1,TRUE),
                   (12,'bojan','x','Bojan B','bojan@example.mk','CANDIDATE',2,TRUE),
                   (13,'vera','x','Vera V','vera@example.mk','CANDIDATE',3,TRUE),
                   (14,'goran','x','Goran G','goran@example.mk','CANDIDATE',4,TRUE),
                   (15,'dana','x','Dana D','dana@example.mk','CANDIDATE',5,TRUE);
            INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by)
            VALUES (1,1,'test'), (2,2,'test');
            INSERT INTO application (id,candidate_id,call_study_program_id,application_code,status,submitted_at,proposed_mentor_id)
            VALUES (1,1,1,'INF-0001','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',1),
                   (2,2,1,'INF-0002','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',2),
                   (3,3,2,'KNI-0003','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',2),
                   (4,4,1,'INF-0004','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',3),
                   (5,5,1,'INF-0005','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',4);
            INSERT INTO doctoral_student (id, application_id, matriculation_number, academic_status, ended_reason)
            VALUES (1,1,'M-1','ENROLLED_DOCTORAL',NULL), (2,2,'M-2','ENROLLED_DOCTORAL',NULL),
                   (3,3,'M-3','ENROLLED_DOCTORAL',NULL), (4,4,'M-4','ON_HOLD',NULL),
                   (5,5,'M-5','ENDED','BY_LAW');
            """);
        });
    }

    // ---- Mentors without an account (E3) --------------------------------------------

    @Test
    void names_mentors_of_current_students_with_no_account_or_a_deactivated_one() {
        assertThat(service.mentorsWithoutAccount(COORDINATOR, "k.inf")).containsExactly(
                new MentorWithoutAccount("D Deactivated", "deactivated@example.mk", true, List.of("Goran G (INF)")),
                new MentorWithoutAccount("M Missing", "missing@example.mk", false, List.of("Bojan B (INF)")));
    }

    @Test
    void a_coordinator_sees_only_the_students_of_their_own_programme() {
        assertThat(service.mentorsWithoutAccount(COORDINATOR, "k.kni")).containsExactly(
                new MentorWithoutAccount("M Missing", "missing@example.mk", false, List.of("Vera V (KNI)")));
        assertThat(service.mentorsWithoutAccount(COORDINATOR, "nobody")).isEmpty();
        assertThat(service.mentorsWithoutAccount(ActorRole.SYSTEM_ADMIN, "admin"))
                .extracting(MentorWithoutAccount::students)
                .containsExactly(List.of("Goran G (INF)"), List.of("Bojan B (INF)", "Vera V (KNI)"));
    }

    // ---- Event OPEN tells the students and their mentors (A42.8e, diagram A.1) --------

    private static final Instant DEADLINE = LocalDateTime.of(2098, 3, 1, 12, 0).atZone(ZoneId.systemDefault()).toInstant();

    private long draftKonf1(String academicYear) {
        return jdbc.queryForObject("""
            INSERT INTO activity_event (definition_id, academic_year)
            SELECT id, ? FROM activity_definition WHERE code = 'КОНФ-1' RETURNING id
            """, Long.class, academicYear);
    }

    private void open(long event, Instant deadline) {
        events.step(event, ActivityEventStatus.OPEN, new StepInput(deadline, null, null, null, null), COORDINATOR, "k.inf");
    }

    private List<String> mailed(long event) {
        return jdbc.queryForList("""
            SELECT u.username FROM notification_outbox o JOIN app_user u ON u.id = o.recipient_user_id
             WHERE o.template = 'event-open' AND o.source_type = 'activity_event' AND o.source_id = ? ORDER BY 1
            """, String.class, event);
    }

    @Test
    void opening_a_shared_event_mails_the_enrolled_students_of_every_programme_and_their_mentors() {
        long event = draftKonf1("2097/2098");
        open(event, DEADLINE);

        // Vera (KNI) too: the event is shared (V79). Not goran (on hold), dana (ended); the mentor
        // of Bojan and Vera has no account.
        assertThat(mailed(event)).containsExactly("ana", "bojan", "m.active", "vera");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM in_app_notice WHERE source_id = ?", Long.class, event)).isEqualTo(4);
        assertThat(jdbc.queryForMap("""
                SELECT params->>'kind' AS kind, params->>'ordinal' AS ordinal, params->>'academicYear' AS year,
                       params->>'deadline' AS deadline FROM notification_outbox LIMIT 1
                """)).containsEntry("kind", "CONFERENCE").containsEntry("ordinal", "1")
                .containsEntry("year", "2097/2098").containsEntry("deadline", "2098-03-01T12:00");
    }

    @Test
    void a_student_already_in_play_for_the_obligation_is_not_mailed_but_one_who_withdrew_is() {
        long earlier = draftKonf1("2096/2097"), event = draftKonf1("2097/2098");
        place(earlier, 1, "PASSED");
        place(earlier, 2, "WITHDRAWN");
        open(event, DEADLINE);
        // Ana has passed; Bojan withdrew; Vera (KNI) has not applied to the shared obligation yet.
        assertThat(mailed(event)).containsExactly("bojan", "vera");
    }

    @Test
    void an_event_that_does_not_open_tells_no_one() {
        long event = draftKonf1("2097/2098");
        assertThatThrownBy(() -> open(event, Instant.parse("2020-01-01T00:00:00Z")))
                .isInstanceOf(TransitionNotAllowedException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification_outbox", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM in_app_notice", Long.class)).isZero();
    }

    // ---- Extending the deadline of an open event (V83) ------------------------------------

    private List<String> mailedExtension(long event) {
        return jdbc.queryForList("""
            SELECT u.username FROM notification_outbox o JOIN app_user u ON u.id = o.recipient_user_id
             WHERE o.template = 'deadline-extended' AND o.source_type = 'activity_event' AND o.source_id = ? ORDER BY 1
            """, String.class, event);
    }

    @Test
    void extending_the_deadline_tells_everyone_the_opening_was_announced_to() {
        long event = draftKonf1("2097/2098");
        open(event, DEADLINE);
        place(event, 1, "SUBMITTED");   // Ana has applied since: she and her mentor are told all the same
        place(event, 2, "RETURNED");
        Instant later = DEADLINE.plus(java.time.Duration.ofDays(10));

        events.extendDeadline(event, later, "Барање од студентите", COORDINATOR, "k.kni");

        assertThat(jdbc.queryForObject("SELECT submission_deadline FROM activity_event WHERE id = ?", java.sql.Timestamp.class, event)
                .toInstant()).isEqualTo(later);
        assertThat(jdbc.queryForObject("SELECT status FROM activity_event WHERE id = ?", String.class, event)).isEqualTo("OPEN");
        assertThat(mailedExtension(event)).containsExactly("ana", "bojan", "m.active", "vera")
                .isEqualTo(mailed(event));
        assertThat(jdbc.queryForList("""
                SELECT recipient_user_id FROM in_app_notice WHERE template = 'deadline-extended' AND source_id = ? ORDER BY 1
                """, Long.class, event)).isEqualTo(jdbc.queryForList("""
                SELECT recipient_user_id FROM in_app_notice WHERE template = 'event-open' AND source_id = ? ORDER BY 1
                """, Long.class, event));
        assertThat(jdbc.queryForMap("""
                SELECT params->>'oldDeadline' AS old, params->>'newDeadline' AS new FROM notification_outbox
                 WHERE template = 'deadline-extended' LIMIT 1
                """)).containsEntry("old", "2098-03-01T12:00").containsEntry("new", "2098-03-11T12:00");
        assertThat(jdbc.queryForMap("""
                SELECT actor_user, note FROM activity_event_deadline_change WHERE event_id = ?""", event))
                .containsEntry("actor_user", "k.kni").containsEntry("note", "Барање од студентите");
        assertThat(events.detail(event, COORDINATOR, "k.inf").extensions()).hasSize(1);
        assertThat(service.deliveries(event, COORDINATOR, "k.inf")).extracting(Delivery::template)
                .contains("deadline-extended");
    }

    @Test
    void only_this_event_s_audience_is_told_and_each_extension_tells_them_again() {
        long event = draftKonf1("2097/2098"), other = draftKonf1("2098/2099");
        open(event, DEADLINE);
        place(other, 1, "PASSED");   // the other event's audience is not this one's
        events.extendDeadline(event, DEADLINE.plus(java.time.Duration.ofDays(5)), null, COORDINATOR, "k.inf");
        events.extendDeadline(event, DEADLINE.plus(java.time.Duration.ofDays(9)), null, COORDINATOR, "k.inf");

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM in_app_notice WHERE template = 'deadline-extended' AND source_id = ?
                """, Long.class, event)).isEqualTo(2L * mailed(event).size());
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM in_app_notice WHERE template = 'deadline-extended' AND source_id = ?
                """, Long.class, other)).isZero();
    }

    @Test
    void a_deadline_is_only_extended_later_into_the_future_and_a_refused_one_tells_no_one() {
        long event = draftKonf1("2097/2098");
        open(event, DEADLINE);
        long before = jdbc.queryForObject("SELECT count(*) FROM notification_outbox", Long.class);

        assertThatThrownBy(() -> events.extendDeadline(event, DEADLINE.minusSeconds(60), null, COORDINATOR, "k.inf"))
                .hasMessage("activities.error.extend.notLater");
        assertThatThrownBy(() -> events.extendDeadline(event, DEADLINE, null, COORDINATOR, "k.inf"))
                .hasMessage("activities.error.extend.notLater");
        assertThatThrownBy(() -> events.extendDeadline(event, null, null, COORDINATOR, "k.inf"))
                .hasMessage("activities.error.extend.noDeadline");
        assertThatThrownBy(() -> events.extendDeadline(event, DEADLINE.plusSeconds(60), null, COORDINATOR, "nobody"))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification_outbox", Long.class)).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activity_event_deadline_change", Long.class)).isZero();
        assertThat(events.detail(event, COORDINATOR, "k.inf").mayExtendDeadline()).isTrue();
    }

    @Test
    void a_closed_event_s_deadline_is_not_extended() {
        long event = draftKonf1("2097/2098");
        open(event, DEADLINE);
        events.step(event, ActivityEventStatus.CLOSED, new StepInput(null, null, null, null, null), COORDINATOR, "k.inf");
        Instant later = DEADLINE.plus(java.time.Duration.ofDays(10));

        assertThat(events.detail(event, COORDINATOR, "k.inf").mayExtendDeadline()).isFalse();
        assertThatThrownBy(() -> events.extendDeadline(event, later, null, COORDINATOR, "k.inf"))
                .hasMessage("activities.error.extend.notOpen");
        // The database refuses it too, whoever asks.
        assertThatThrownBy(() -> new TransactionTemplate(txManager).executeWithoutResult(tx ->
                transitions.extendDeadline(event, later, COORDINATOR, "k.inf", null)))
                .hasStackTraceContaining("activity_event_deadline_tg");
        assertThat(mailedExtension(event)).isEmpty();
    }

    /** A submission in a later status, placed with the guards off: how it got there is not under test. */
    private long place(long event, long student, String status) {
        return new TransactionTemplate(txManager).execute(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            return jdbc.queryForObject("""
                INSERT INTO activity_submission (doctoral_student_id, event_id, definition_id, title, status)
                SELECT ?, id, definition_id, 'T', ? FROM activity_event WHERE id = ? RETURNING id
                """, Long.class, student, status, event);
        });
    }

    // ---- Deliveries -----------------------------------------------------------------

    private long event, other;

    private void mails() {
        event = draftKonf1("2097/2098");
        other = draftKonf1("2098/2099");
        long submission = place(event, 1, "RETURNED"), elsewhere = place(other, 2, "RETURNED");
        jdbc.update("""
            INSERT INTO notification_outbox (recipient_user_id, recipient_email, template, status, attempts, last_error,
                                             sent_at, source_type, source_id)
            VALUES (1,'k.inf@example.mk','event-open','SENT',1,NULL,now(),'activity_event',?1),
                   (3,NULL,'event-open','PENDING',0,NULL,NULL,'activity_event',?1),
                   (4,'deactivated@example.mk','event-open','FAILED',10,'550 no such user',NULL,'activity_event',?1),
                   (2,NULL,'event-open','NO_ADDRESS',0,NULL,NULL,'activity_event',?1),
                   (11,NULL,'submission-returned','PENDING',0,NULL,NULL,'activity_submission',?2),
                   (1,NULL,'event-open','PENDING',0,NULL,NULL,'activity_event',?3),
                   (12,NULL,'submission-returned','PENDING',0,NULL,NULL,'activity_submission',?4)
            """.replace("?1", "" + event).replace("?2", "" + submission)
                .replace("?3", "" + other).replace("?4", "" + elsewhere));
    }

    @Test
    void lists_the_mails_of_the_event_and_its_submissions_with_the_problems_first() {
        mails();
        List<Delivery> d = service.deliveries(event, COORDINATOR, "k.inf");

        assertThat(d).extracting(Delivery::status).containsExactly("FAILED", "NO_ADDRESS", "PENDING", "PENDING", "SENT");
        assertThat(d).extracting(Delivery::recipient)
                .containsExactly("D Deactivated", "K KNI", "A Active", "Ana A", "K INF");
        assertThat(d.get(0).address()).isEqualTo("deactivated@example.mk");
        assertThat(d.get(0).attempts()).isEqualTo(10);
        assertThat(d.get(0).nextAttemptAt()).as("given up").isNull();
        assertThat(d.get(2).nextAttemptAt()).isNotNull();
        assertThat(d.get(3).template()).isEqualTo("submission-returned");
        assertThat(d.get(4).sentAt()).isNotNull();
    }

    @Test
    void an_event_without_mails_or_submissions_has_an_empty_list() {
        assertThat(service.deliveries(draftKonf1("2097/2098"), COORDINATOR, "k.inf")).isEmpty();
    }

    @Test
    void the_shared_event_s_mails_are_any_coordinator_s_but_not_one_without_a_programme() {
        mails();
        assertThat(service.deliveries(event, COORDINATOR, "k.kni")).hasSize(5);
        assertThatThrownBy(() -> service.deliveries(event, COORDINATOR, "nobody"))
                .isInstanceOf(AccessDeniedException.class);
    }
}
