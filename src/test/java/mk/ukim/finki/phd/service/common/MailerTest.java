package mk.ukim.finki.phd.service.common;

import jakarta.mail.Address;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import mk.ukim.finki.phd.config.MailConfig;
import mk.ukim.finki.phd.config.MailSettings;
import mk.ukim.finki.phd.service.common.impl.LoggingMailer;
import mk.ukim.finki.phd.service.common.impl.SmtpMailer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.mail.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A42.8a: the mail infrastructure. No Spring application context with a database and no mail
 * server: the SMTP path is checked against a mocked {@link JavaMailSender}, and the bean
 * selection with an {@link ApplicationContextRunner}. Real delivery is tried by hand against
 * Mailpit (STEP-BY-STEP.md).
 */
@ExtendWith(OutputCaptureExtension.class)
class MailerTest {

    private static final String BODY = "Почитувана Ана, пријавите за КОНФ-2 се отворени до 20.03.";

    // ── MailMessage ────────────────────────────────────────────────────────────────────

    @Test
    void a_message_needs_a_recipient_and_a_subject() {
        assertThatThrownBy(() -> MailMessage.text(" ", "s", "b")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MailMessage.text("a@b.mk", "", "b")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MailMessage.text("a@b.mk", "s", null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void the_recipient_is_masked_and_the_body_never_printed() {
        MailMessage m = MailMessage.text("ana.stojanova@students.finki.ukim.mk", "КОНФ-2", BODY);

        assertThat(m.maskedRecipient()).isEqualTo("a***@students.finki.ukim.mk");
        assertThat(m.toString()).doesNotContain("ana.stojanova").doesNotContain(BODY);
        assertThat(MailMessage.text("no-at-sign", "s", "b").maskedRecipient()).isEqualTo("***");
    }

    // ── LoggingMailer ──────────────────────────────────────────────────────────────────

    @Test
    void the_logging_mailer_logs_subject_and_masked_address_but_not_the_body(CapturedOutput out) {
        // ASCII on purpose: a Windows console turns Cyrillic into "?", and then "does not
        // contain the body" would pass whether or not the body was logged.
        String body = "body-marker-7f3a: applications for KONF-2 are open";
        new LoggingMailer().send(MailMessage.text("ana.stojanova@finki.ukim.mk", "KONF-2 is open", body));

        assertThat(out.getOut())
                .contains("a***@finki.ukim.mk")
                .contains("KONF-2 is open")
                .doesNotContain("ana.stojanova")
                .doesNotContain("body-marker-7f3a");
    }

    // ── SmtpMailer ─────────────────────────────────────────────────────────────────────

    @Test
    void smtp_sends_plain_text_with_the_configured_sender_in_utf8() throws Exception {
        JavaMailSender sender = senderReturningRealMessages();
        SmtpMailer mailer = smtp(sender, new MailSettings("smtp", "doktorski@finki.ukim.mk", "ФИНКИ", "sluzba@finki.ukim.mk", null));

        mailer.send(MailMessage.text("ana@finki.ukim.mk", "Пријави за КОНФ-2", BODY));

        MimeMessage sent = captureSent(sender);
        assertThat(sent.getFrom()).extracting(Address::toString)
                .singleElement().asString().contains("doktorski@finki.ukim.mk");
        assertThat(((InternetAddress) sent.getFrom()[0]).getPersonal()).isEqualTo("ФИНКИ");
        assertThat(sent.getReplyTo()).extracting(Address::toString).containsExactly("sluzba@finki.ukim.mk");
        assertThat(sent.getAllRecipients()).extracting(Address::toString).containsExactly("ana@finki.ukim.mk");
        assertThat(sent.getSubject()).isEqualTo("Пријави за КОНФ-2");
        assertThat(sent.getContent()).isEqualTo(BODY);
        assertThat(sent.getContentType()).containsIgnoringCase("utf-8");
    }

    @Test
    void smtp_sends_html_as_an_alternative_to_the_text() throws Exception {
        JavaMailSender sender = senderReturningRealMessages();
        smtp(sender, new MailSettings("smtp", "doktorski@finki.ukim.mk", null, null, null))
                .send(new MailMessage("ana@finki.ukim.mk", "s", BODY, "<p>" + BODY + "</p>"));

        MimeMessage sent = captureSent(sender);
        assertThat(sent.getContent()).isInstanceOf(MimeMultipart.class);
        assertThat(sent.getReplyTo()).extracting(Address::toString)
                .containsExactly("doktorski@finki.ukim.mk");   // no reply-to: replies go to the sender
    }

    /** Demo accounts carry addresses that may belong to real people: a redirect must leave none of them. */
    @Test
    void a_redirect_sends_every_mail_to_one_inbox_and_names_the_recipient() throws Exception {
        JavaMailSender sender = senderReturningRealMessages();
        smtp(sender, new MailSettings("smtp", "me@example.com", null, null, "me@example.com"))
                .send(MailMessage.text("ana@finki.ukim.mk", "КОНФ-2", BODY));

        MimeMessage sent = captureSent(sender);
        assertThat(sent.getAllRecipients()).extracting(Address::toString).containsExactly("me@example.com");
        assertThat(sent.getSubject()).isEqualTo("[ana@finki.ukim.mk] КОНФ-2");
    }

    @Test
    void a_server_failure_becomes_a_mail_delivery_exception_without_the_full_address() {
        JavaMailSender sender = senderReturningRealMessages();
        doThrow(new MailSendException("connection refused")).when(sender).send(any(MimeMessage.class));
        SmtpMailer mailer = smtp(sender, new MailSettings("smtp", "doktorski@finki.ukim.mk", null, null, null));

        assertThatThrownBy(() -> mailer.send(MailMessage.text("ana.stojanova@finki.ukim.mk", "s", BODY)))
                .isInstanceOf(MailDeliveryException.class)
                .hasMessageNotContaining("ana.stojanova")
                .hasCauseInstanceOf(MailSendException.class);
    }

    // ── Which Mailer runs (phd.mail.transport) ─────────────────────────────────────────

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class))
            .withUserConfiguration(MailConfig.class, LoggingMailer.class, SmtpMailer.class);

    @Test
    void without_configuration_the_logging_mailer_runs() {
        context.run(ctx -> assertThat(ctx).hasSingleBean(Mailer.class).getBean(Mailer.class)
                .isInstanceOf(LoggingMailer.class));
    }

    @Test
    void smtp_with_a_host_and_a_sender_runs_the_smtp_mailer() {
        context.withPropertyValues("phd.mail.transport=smtp", "phd.mail.from=doktorski@finki.ukim.mk",
                        "spring.mail.host=localhost", "spring.mail.port=1025")
                .run(ctx -> assertThat(ctx).hasSingleBean(Mailer.class).getBean(Mailer.class)
                        .isInstanceOf(SmtpMailer.class));
    }

    @Test
    void smtp_without_a_sender_refuses_to_start() {
        context.withPropertyValues("phd.mail.transport=smtp", "spring.mail.host=localhost")
                .run(ctx -> assertThat(ctx).hasFailed().getFailure()
                        .rootCause().hasMessageContaining("phd.mail.from"));
    }

    @Test
    void an_unset_variable_for_the_sender_or_the_redirect_refuses_to_start() {
        context.withPropertyValues("phd.mail.transport=smtp", "spring.mail.host=localhost", "phd.mail.from=${NOT_SET_X}")
                .run(ctx -> assertThat(ctx).hasFailed().getFailure().rootCause().hasMessageContaining("phd.mail.from"));
        context.withPropertyValues("phd.mail.transport=smtp", "spring.mail.host=localhost", "phd.mail.from=a@b.mk",
                        "phd.mail.redirect-to=${NOT_SET_X}")
                .run(ctx -> assertThat(ctx).hasFailed().getFailure().rootCause().hasMessageContaining("redirect-to"));
    }

    @Test
    void smtp_without_a_host_refuses_to_start() {
        context.withPropertyValues("phd.mail.transport=smtp", "phd.mail.from=doktorski@finki.ukim.mk")
                .run(ctx -> assertThat(ctx).hasFailed().getFailure()
                        .rootCause().hasMessageContaining("spring.mail.host"));
    }

    @Test
    void an_unknown_transport_refuses_to_start() {
        context.withPropertyValues("phd.mail.transport=smpt")
                .run(ctx -> assertThat(ctx).hasFailed().getFailure()
                        .rootCause().hasMessageContaining("phd.mail.transport"));
    }

    // ── helpers ────────────────────────────────────────────────────────────────────────

    private static JavaMailSender senderReturningRealMessages() {
        JavaMailSender sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
        return sender;
    }

    private static SmtpMailer smtp(JavaMailSender sender, MailSettings settings) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory(Map.of("sender", sender));
        return new SmtpMailer(beans.getBeanProvider(JavaMailSender.class), settings);
    }

    private static MimeMessage captureSent(JavaMailSender sender) throws Exception {
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(captor.capture());
        MimeMessage sent = captor.getValue();
        sent.saveChanges();   // computes the headers (Content-Type, charset) the way a send would
        return sent;
    }
}
