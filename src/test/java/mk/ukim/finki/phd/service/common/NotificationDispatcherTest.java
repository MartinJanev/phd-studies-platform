package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.config.MailConfig;
import mk.ukim.finki.phd.config.MailDispatchSchedule;
import mk.ukim.finki.phd.service.common.impl.LoggingMailer;
import mk.ukim.finki.phd.service.common.impl.NotificationDispatcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * A42.8d: the dispatcher against V55's outbox, sending through the {@link LoggingMailer} (spied
 * on, so a test can make it fail). The renderer is a stand-in until A42.8e. The timer is off
 * (src/test/resources/config); each test calls {@link NotificationDispatcher#dispatchDue()}.
 *
 * <p>Batch of 3, 3 attempts, first retry after 10 minutes. Accounts: 1 Ana, 2 Bojan, 3 no address.
 */
@SpringBootTest(properties = {"phd.mail.dispatch.batch-size=3", "phd.mail.dispatch.max-attempts=3",
        "phd.mail.dispatch.first-retry=10m"})
@Testcontainers
class NotificationDispatcherTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @TestConfiguration
    static class Renderer {
        /** Subject "template/locale/who"; a mail whose "who" is "broken" cannot be rendered. */
        @Bean
        MailRenderer renderer() {
            return (n, to) -> {
                if ("broken".equals(n.params().get("who"))) throw new IllegalStateException("no such template");
                return MailMessage.text(to, n.template() + "/" + n.locale() + "/" + n.params().get("who"), "body");
            };
        }
    }

    @Autowired NotificationDispatcher dispatcher;
    @Autowired NotificationService notifications;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;
    @SpyBean LoggingMailer mailer;

    private static final long ANA = 1, BOJAN = 2, BLANK = 3;

    @BeforeEach
    void seed() {
        jdbc.execute("TRUNCATE notification_outbox, in_app_notice, app_user RESTART IDENTITY CASCADE");
        jdbc.execute("""
            INSERT INTO app_user (id, username, password_hash, full_name, email, role)
            VALUES (1,'ana','x','Ana',' ana@finki.ukim.mk ','ADMIN_OFFICE'),
                   (2,'bojan','x','Bojan','bojan@finki.ukim.mk','ADMIN_OFFICE'),
                   (3,'blank','x','Blank','  ','ADMIN_OFFICE');
            SELECT setval(pg_get_serial_sequence('app_user','id'), 3);
            """);
    }

    /** A due mail (by {@code minutesAgo}, so the order is known); returns its id. */
    private long queue(long user, String who, int minutesAgo) {
        return jdbc.queryForObject("""
            INSERT INTO notification_outbox (recipient_user_id, template, params, next_attempt_at)
            VALUES (?, 'event-open', jsonb_build_object('who', ?::text), now() - make_interval(mins => ?))
            RETURNING id
            """, Long.class, user, who, minutesAgo);
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM notification_outbox WHERE id = ?", id);
    }

    /** Minutes until the next attempt, rounded. */
    private long waitMinutes(long id) {
        return jdbc.queryForObject("""
            SELECT round(extract(epoch FROM next_attempt_at - now()) / 60) FROM notification_outbox WHERE id = ?
            """, Long.class, id);
    }

    private void makeDue(long id) {
        jdbc.update("UPDATE notification_outbox SET next_attempt_at = now() - interval '1 minute' WHERE id = ?", id);
    }

    private void serverDown() {
        doThrow(new MailDeliveryException("could not send the mail to a***@finki.ukim.mk",
                new IllegalStateException("421 try again later"))).when(mailer).send(any());
    }

    private List<String> sentSubjects() {
        ArgumentCaptor<MailMessage> sent = ArgumentCaptor.forClass(MailMessage.class);
        verify(mailer, atLeastOnce()).send(sent.capture());
        return sent.getAllValues().stream().map(MailMessage::subject).toList();
    }

    // ---- Sending ------------------------------------------------------------------

    @Test
    void sends_what_enqueue_wrote_and_records_where_it_went() {
        new TransactionTemplate(txManager).executeWithoutResult(tx -> notifications.enqueue(
                NotificationService.Notification.of("event-open", Map.of("who", "Ана")).in("en").about("activity_event", 7),
                List.of(NotificationService.Recipient.user(ANA))));

        assertThat(dispatcher.dispatchDue()).isEqualTo(1);

        ArgumentCaptor<MailMessage> sent = ArgumentCaptor.forClass(MailMessage.class);
        verify(mailer).send(sent.capture());
        assertThat(sent.getValue().to()).isEqualTo("ana@finki.ukim.mk");
        assertThat(sent.getValue().subject()).isEqualTo("event-open/en/Ана");
        assertThat(jdbc.queryForMap("SELECT * FROM notification_outbox"))
                .containsEntry("status", "SENT").containsEntry("attempts", 1)
                .containsEntry("recipient_email", "ana@finki.ukim.mk").containsEntry("last_error", null)
                .containsEntry("source_id", 7L)
                .hasEntrySatisfying("sent_at", at -> assertThat(at).isNotNull());
    }

    @Test
    void a_sent_mail_is_not_sent_again() {
        queue(ANA, "a", 1);
        dispatcher.dispatchDue();
        assertThat(dispatcher.dispatchDue()).isZero();
        verify(mailer, times(1)).send(any());
    }

    @Test
    void a_mail_that_is_not_due_waits() {
        long id = queue(ANA, "a", -5);
        assertThat(dispatcher.dispatchDue()).isZero();
        assertThat(row(id)).containsEntry("status", "PENDING").containsEntry("attempts", 0);
        verify(mailer, never()).send(any());
    }

    @Test
    void one_run_sends_at_most_a_batch_oldest_first() {
        queue(ANA, "4th", 1);
        queue(ANA, "1st", 9);
        queue(ANA, "3rd", 2);
        queue(ANA, "2nd", 5);

        assertThat(dispatcher.dispatchDue()).isEqualTo(3);
        assertThat(sentSubjects()).containsExactly("event-open/mk/1st", "event-open/mk/2nd", "event-open/mk/3rd");
        assertThat(dispatcher.dispatchDue()).isEqualTo(1);
    }

    @Test
    void an_account_without_an_address_is_no_address_and_not_an_attempt() {
        long id = queue(BLANK, "a", 1);
        assertThat(dispatcher.dispatchDue()).isEqualTo(1);
        assertThat(row(id)).containsEntry("status", "NO_ADDRESS").containsEntry("attempts", 0)
                .containsEntry("recipient_email", null);
        verify(mailer, never()).send(any());
    }

    // ---- Failing ------------------------------------------------------------------

    @Test
    void a_failure_is_retried_with_a_doubling_wait_and_then_given_up() {
        serverDown();
        long id = queue(ANA, "a", 1);

        dispatcher.dispatchDue();
        assertThat(row(id)).containsEntry("status", "PENDING").containsEntry("attempts", 1)
                .containsEntry("recipient_email", "ana@finki.ukim.mk");
        assertThat((String) row(id).get("last_error")).contains("421 try again later");
        assertThat(waitMinutes(id)).isEqualTo(10);
        assertThat(dispatcher.dispatchDue()).as("not before its time").isZero();

        makeDue(id);
        dispatcher.dispatchDue();
        assertThat(row(id)).containsEntry("status", "PENDING").containsEntry("attempts", 2);
        assertThat(waitMinutes(id)).isEqualTo(20);

        makeDue(id);
        dispatcher.dispatchDue();
        assertThat(row(id)).containsEntry("status", "FAILED").containsEntry("attempts", 3)
                .containsEntry("sent_at", null);
        assertThat((String) row(id).get("last_error")).contains("421 try again later");

        makeDue(id);
        assertThat(dispatcher.dispatchDue()).as("FAILED is not picked up again").isZero();
        verify(mailer, times(3)).send(any());
    }

    @Test
    void a_retry_uses_the_address_as_it_is_now() {
        serverDown();
        long corrected = queue(ANA, "a", 2), removed = queue(BOJAN, "b", 1);
        dispatcher.dispatchDue();

        jdbc.update("UPDATE app_user SET email = 'ana.nova@finki.ukim.mk' WHERE id = ?", ANA);
        jdbc.update("UPDATE app_user SET email = '' WHERE id = ?", BOJAN);
        doCallRealMethod().when(mailer).send(any());
        makeDue(corrected);
        makeDue(removed);
        dispatcher.dispatchDue();

        assertThat(row(corrected)).containsEntry("status", "SENT").containsEntry("attempts", 2)
                .containsEntry("recipient_email", "ana.nova@finki.ukim.mk");
        assertThat(row(removed)).containsEntry("status", "NO_ADDRESS").containsEntry("recipient_email", null);
    }

    @Test
    void one_mail_that_cannot_be_rendered_does_not_stop_the_others() {
        long broken = queue(ANA, "broken", 5), fine = queue(BOJAN, "b", 1);

        assertThat(dispatcher.dispatchDue()).isEqualTo(2);
        assertThat(row(broken)).containsEntry("status", "PENDING").containsEntry("attempts", 1);
        assertThat((String) row(broken).get("last_error")).contains("no such template");
        assertThat(row(fine)).containsEntry("status", "SENT");
    }

    // ---- Two instances ------------------------------------------------------------

    @Test
    void a_mail_another_instance_is_sending_is_skipped_not_waited_for() throws Exception {
        long held = queue(ANA, "held", 5), free = queue(BOJAN, "free", 1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(call -> {
            MailMessage m = call.getArgument(0);
            if (m.subject().endsWith("/held")) release.await(30, TimeUnit.SECONDS);
            return null;
        }).when(mailer).send(any());

        CompletableFuture<Integer> first = CompletableFuture.supplyAsync(dispatcher::dispatchDue);
        try {
            verify(mailer, timeout(10_000)).send(any());   // the first instance is now inside "held"

            assertThat(CompletableFuture.supplyAsync(dispatcher::dispatchDue).get(10, TimeUnit.SECONDS)).isEqualTo(1);
            assertThat(row(free)).containsEntry("status", "SENT");
            assertThat(row(held)).as("still uncommitted").containsEntry("status", "PENDING");
        } finally {
            release.countDown();
        }
        assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(1);
        assertThat(row(held)).containsEntry("status", "SENT").containsEntry("attempts", 1);
        verify(mailer, times(2)).send(any());
    }

    // ---- Wiring -------------------------------------------------------------------

    @Test
    void without_a_renderer_mails_stay_pending() {
        long id = queue(ANA, "a", 1);
        NotificationDispatcher idle = new NotificationDispatcher(null,
                new StaticListableBeanFactory().getBeanProvider(MailRenderer.class), mailer, null, txManager);

        assertThat(idle.dispatchDue()).isZero();
        assertThat(row(id)).containsEntry("status", "PENDING").containsEntry("attempts", 0);
    }

    private static ApplicationContextRunner schedule(NotificationDispatcher dispatcher) {
        return new ApplicationContextRunner()
                .withUserConfiguration(MailConfig.class, MailDispatchSchedule.class)
                .withBean(NotificationDispatcher.class, () -> dispatcher);
    }

    @Test
    void the_schedule_runs_the_dispatcher_again_and_again() {
        NotificationDispatcher scheduled = mock(NotificationDispatcher.class);
        schedule(scheduled).withPropertyValues("phd.mail.dispatch.interval=20ms")
                .run(ctx -> verify(scheduled, timeout(5_000).atLeast(3)).dispatchDue());
    }

    @Test
    void the_schedule_can_be_turned_off() {
        schedule(mock(NotificationDispatcher.class)).withPropertyValues("phd.mail.dispatch.enabled=false")
                .run(ctx -> assertThat(ctx).hasNotFailed().doesNotHaveBean(MailDispatchSchedule.class));
    }

    @Test
    void settings_that_would_never_send_refuse_to_start() {
        for (String bad : List.of("interval=0s", "batch-size=0", "max-attempts=0", "first-retry=0s")) {
            schedule(mock(NotificationDispatcher.class)).withPropertyValues("phd.mail.dispatch." + bad)
                    .run(ctx -> assertThat(ctx).hasFailed().getFailure()
                            .rootCause().hasMessageContaining("phd.mail.dispatch." + bad.split("=")[0]));
        }
    }
}
