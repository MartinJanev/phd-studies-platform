package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.common.InAppNotice;
import mk.ukim.finki.phd.model.common.NotificationOutbox;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.InAppNoticeRepository;
import mk.ukim.finki.phd.repository.common.NotificationOutboxRepository;
import mk.ukim.finki.phd.service.common.NotificationService.Notification;
import mk.ukim.finki.phd.service.common.NotificationService.Recipient;
import mk.ukim.finki.phd.service.common.NotificationService.Result;
import mk.ukim.finki.phd.service.common.impl.NotificationServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A42.8c: {@link NotificationService#enqueue} against V55's outbox and V56's notices.
 *
 * <p>Accounts: 1 Ana (candidate 1), 2 Marija (mentor 1), 3 Marija again as coordinator on the
 * same address in other case (E4), 4 an inactive admin, 5 and 6 two accounts with no address.
 * Candidate 2 and mentor 2 have no account (E3).
 */
@SpringBootTest
@Testcontainers
class NotificationServiceTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired NotificationService service;
    @Autowired AppUserRepository users;
    @Autowired InAppNoticeRepository notices;
    @Autowired NotificationOutboxRepository outbox;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    private static final long ANA = 1, MARIJA_MENTOR = 2, MARIJA_COORD = 3, INACTIVE = 4, BLANK1 = 5, BLANK2 = 6;
    private static final Notification OPEN = Notification.of("event-open", Map.of("deadline", "2027-03-20"));

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE notification_outbox, in_app_notice, app_user, mentor, professor, candidate
            RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ana','A','ana@example.mk',DATE '1998-04-12','MK','NATIONAL_ID','120'),
                   (2,'Bojan','B','bojan@example.mk',DATE '1997-01-01','MK','NATIONAL_ID','130');
            INSERT INTO professor (id, first_name, last_name, email)
            VALUES (1,'Marija','M','marija@finki.ukim.mk'), (2,'Petar','P','petar@finki.ukim.mk');
            INSERT INTO mentor (id, professor_id) VALUES (1,1), (2,2);
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, candidate_id, mentor_id, active)
            VALUES (1,'ana','x','Ana','ana@example.mk','CANDIDATE',1,NULL,TRUE),
                   (2,'marija','x','Marija','marija@finki.ukim.mk','MENTOR',NULL,1,TRUE),
                   (3,'marija.k','x','Marija','  Marija@FINKI.ukim.mk ','COORDINATOR',NULL,NULL,TRUE),
                   (4,'old','x','Old','old@finki.ukim.mk','ADMIN_OFFICE',NULL,NULL,FALSE),
                   (5,'blank1','x','B1','','ADMIN_OFFICE',NULL,NULL,TRUE),
                   (6,'blank2','x','B2','','ADMIN_OFFICE',NULL,NULL,TRUE);
            SELECT setval(pg_get_serial_sequence('app_user','id'), 6);
            """);
    }

    private Result inTx(Notification n, List<Recipient> to) {
        return new TransactionTemplate(txManager).execute(tx -> service.enqueue(n, to));
    }

    private static List<Long> recipients(List<?> rows) {
        return rows.stream().map(r -> r instanceof InAppNotice n ? n.getRecipient().getId()
                : ((NotificationOutbox) r).getRecipient().getId()).toList();
    }

    // ---- The caller's transaction -----------------------------------------------

    @Test
    void refuses_to_run_outside_a_transaction() {
        assertThatThrownBy(() -> service.enqueue(OPEN, List.of(Recipient.user(ANA))))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM in_app_notice", Long.class)).isZero();
    }

    @Test
    void a_rollback_leaves_neither_notice_nor_mail() {
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            service.enqueue(OPEN, List.of(Recipient.user(ANA)));
            tx.setRollbackOnly();
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM in_app_notice", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification_outbox", Long.class)).isZero();
    }

    // ---- What is written ----------------------------------------------------------

    @Test
    void writes_a_notice_and_a_pending_mail_with_what_to_say() {
        Result r = inTx(OPEN.about("activity_event", 7).in("en"), List.of(Recipient.candidate(1)));

        assertThat(recipients(r.notices())).containsExactly(ANA);
        assertThat(recipients(r.mails())).containsExactly(ANA);
        assertThat(r.unreachable()).isEmpty();

        Map<String, Object> mail = jdbc.queryForMap("SELECT * FROM notification_outbox");
        assertThat(mail).containsEntry("template", "event-open").containsEntry("locale", "en")
                .containsEntry("status", "PENDING").containsEntry("attempts", 0)
                .containsEntry("source_type", "activity_event").containsEntry("source_id", 7L)
                .containsEntry("recipient_email", null);
        assertThat(jdbc.queryForObject("SELECT params->>'deadline' FROM notification_outbox", String.class))
                .isEqualTo("2027-03-20");

        Map<String, Object> notice = jdbc.queryForMap("SELECT * FROM in_app_notice");
        assertThat(notice).containsEntry("template", "event-open").containsEntry("source_id", 7L)
                .containsEntry("read_at", null);
        assertThat(jdbc.queryForObject("SELECT params->>'deadline' FROM in_app_notice", String.class))
                .isEqualTo("2027-03-20");
    }

    @Test
    void resolves_candidates_and_mentors_to_their_accounts() {
        Result r = inTx(OPEN, List.of(Recipient.candidate(1), Recipient.mentor(1)));
        assertThat(recipients(r.notices())).containsExactly(ANA, MARIJA_MENTOR);
    }

    // ---- Duplicates (E4) ----------------------------------------------------------

    @Test
    void one_notice_per_account_however_often_it_is_named() {
        Result r = inTx(OPEN, List.of(Recipient.mentor(1), Recipient.user(MARIJA_MENTOR), Recipient.mentor(1)));
        assertThat(recipients(r.notices())).containsExactly(MARIJA_MENTOR);
        assertThat(recipients(r.mails())).containsExactly(MARIJA_MENTOR);
    }

    @Test
    void two_accounts_on_one_address_both_see_it_but_are_mailed_once() {
        Result r = inTx(OPEN, List.of(Recipient.user(MARIJA_MENTOR), Recipient.user(MARIJA_COORD)));
        assertThat(recipients(r.notices())).containsExactly(MARIJA_MENTOR, MARIJA_COORD);
        assertThat(recipients(r.mails())).containsExactly(MARIJA_MENTOR);
    }

    @Test
    void accounts_without_an_address_are_each_kept_for_the_dispatcher_to_flag() {
        Result r = inTx(OPEN, List.of(Recipient.user(BLANK1), Recipient.user(BLANK2)));
        assertThat(recipients(r.mails())).containsExactly(BLANK1, BLANK2);
    }

    // ---- Switched off (E5) --------------------------------------------------------

    @Test
    void a_template_switched_off_is_shown_but_not_mailed() {
        NotificationService off = new NotificationServiceImpl(users, notices, outbox, Set.of("event-open"));
        Result r = new TransactionTemplate(txManager).execute(tx -> off.enqueue(OPEN, List.of(Recipient.user(ANA))));
        assertThat(recipients(r.notices())).containsExactly(ANA);
        assertThat(r.mails()).isEmpty();

        Result other = new TransactionTemplate(txManager).execute(tx -> off.enqueue(
                Notification.of("other", Map.of()), List.of(Recipient.user(ANA))));
        assertThat(recipients(other.mails())).containsExactly(ANA);
    }

    // ---- Nobody to tell (E3) ------------------------------------------------------

    @Test
    void no_account_or_an_inactive_one_is_reported_not_written() {
        List<Recipient> nobody = List.of(Recipient.candidate(2), Recipient.mentor(2),
                Recipient.user(INACTIVE), Recipient.user(99));
        Result r = inTx(OPEN, nobody);

        assertThat(r.notices()).isEmpty();
        assertThat(r.mails()).isEmpty();
        assertThat(r.unreachable()).containsExactlyElementsOf(nobody);
    }

    @Test
    void an_empty_list_writes_nothing() {
        Result r = inTx(OPEN, List.of());
        assertThat(r.notices()).isEmpty();
        assertThat(r.mails()).isEmpty();
    }

    // ---- What may be said ---------------------------------------------------------

    @Test
    void refuses_what_the_tables_would_refuse() {
        assertThatThrownBy(() -> Notification.of("../secret", Map.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OPEN.in("de")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OPEN.about("Activity Event", 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Notification("event-open", Map.of(), "mk", "activity_event", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(Notification.of("event-open", null).params()).isEmpty();
    }
}
