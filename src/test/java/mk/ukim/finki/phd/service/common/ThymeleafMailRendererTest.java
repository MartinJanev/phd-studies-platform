package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.enumerations.ActivityKind;
import mk.ukim.finki.phd.service.activities.ActivityNotifications;
import mk.ukim.finki.phd.service.common.NotificationService.Notification;
import mk.ukim.finki.phd.service.common.impl.ThymeleafMailRenderer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.context.MessageSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.thymeleaf.ThymeleafAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A42.8e: every mail, rendered from the real templates and bundles. No database, no mail server. */
@SpringBootTest(classes = ThymeleafMailRenderer.class, webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ImportAutoConfiguration({ThymeleafAutoConfiguration.class, MessageSourceAutoConfiguration.class})
class ThymeleafMailRendererTest {

    private static final String TO = "ana@finki.ukim.mk";

    @Autowired MailRenderer renderer;

    private static Notification open() {
        return ActivityNotifications.eventOpen(7, ActivityKind.CONFERENCE, 2, "2026/2027", LocalDateTime.of(2027, 3, 20, 12, 0));
    }

    private static Notification returned(String reason) {
        return ActivityNotifications.submissionReturned(9, ActivityKind.SEMINAR, 1, "2026/2027", reason);
    }

    // ---- What each mail says ------------------------------------------------------

    @Test
    void an_open_event_names_the_activity_and_the_deadline_for_students_and_mentors() {
        MailMessage m = renderer.render(open(), TO);

        assertThat(m.to()).isEqualTo(TO);
        assertThat(m.subject()).isEqualTo("Отворени се пријавите: Годишна конференција 2 (КОНФ-2), рок 20.03.2027 12:00");
        assertThat(m.textBody()).isEqualTo("""
                Докторски студии — ФИНКИ

                Почитувани,

                Отворени се пријавите за „Годишна конференција 2 (КОНФ-2)“ во академската 2026/2027 година.

                Краен рок за поднесување: 20.03.2027 12:00

                Ако сте докторанд со оваа обврска, пополнете ја пријавата и поднесете ја со потребните документи најдоцна до овој рок.

                Ако сте ментор, ја добивате пораката затоа што Ваш докторанд ја има оваа обврска.

                Оваа порака е испратена автоматски од системот за докторски студии на ФИНКИ.""");
        assertThat(m.htmlBody()).contains("lang=\"mk\"").contains("20.03.2027 12:00").doesNotContain(" th:");
    }

    @Test
    void an_extended_deadline_names_the_new_and_the_previous_deadline_in_both_languages() {
        Notification extended = ActivityNotifications.deadlineExtended(7, ActivityKind.SEMINAR, 1, "2026/2027",
                LocalDateTime.of(2027, 3, 20, 12, 0), LocalDateTime.of(2027, 3, 27, 23, 59));

        MailMessage m = renderer.render(extended, TO);
        assertThat(m.subject()).isEqualTo("Продолжен рок за пријавување: Докторски семинар 1 (СЕМ-1), нов рок 27.03.2027 23:59");
        assertThat(m.textBody())
                .contains("Рокот за пријавување за „Докторски семинар 1 (СЕМ-1)“ во академската 2026/2027 година е продолжен.")
                .contains("Нов краен рок за поднесување: 27.03.2027 23:59")
                .contains("Претходниот рок беше 20.03.2027 12:00.")
                .contains("Ако сте ментор");

        MailMessage en = renderer.render(extended.in("en"), TO);
        assertThat(en.subject()).isEqualTo("Deadline extended: Doctoral seminar 1 (SEM-1), new deadline 27.03.2027 23:59");
        assertThat(en.textBody()).contains("The previous deadline was 20.03.2027 12:00.").doesNotContain("{");
    }

    @Test
    void a_returned_submission_gives_the_reason_with_its_line_breaks() {
        MailMessage m = renderer.render(returned("Недостасува O9-ПДС.\r\nТрудот има 4 страници."), TO);

        assertThat(m.subject()).isEqualTo("Пријавата е вратена за исправка: Докторски семинар 1 (СЕМ-1)");
        assertThat(m.textBody()).contains("Причина:\n\nНедостасува O9-ПДС.\nТрудот има 4 страници.\n\nИсправете ја");
        assertThat(m.htmlBody()).contains("Недостасува O9-ПДС.<br>Трудот има 4 страници.</p>");
    }

    @Test
    void the_mail_is_in_the_language_of_the_row() {
        MailMessage m = renderer.render(open().in("en"), TO);
        assertThat(m.subject()).isEqualTo("Applications are open: Annual conference 2 (KONF-2), deadline 20.03.2027 12:00");
        assertThat(m.textBody()).startsWith("Doctoral Studies — FINKI\n\nHello,").doesNotContain("{");
        assertThat(m.htmlBody()).contains("lang=\"en\"");
    }

    @Test
    void what_a_person_typed_is_text_not_markup() {
        MailMessage m = renderer.render(returned("<img src=x onerror=alert(1)> & \"a < b\""), TO);
        assertThat(m.htmlBody()).doesNotContain("<img").contains("&lt;img");
        assertThat(m.textBody()).contains("<img src=x onerror=alert(1)> & \"a < b\"");
    }

    // ---- Nothing broken goes out --------------------------------------------------

    @Test
    void a_missing_template_key_or_parameter_is_an_error_not_a_mail() {
        assertThatThrownBy(() -> renderer.render(Notification.of("no-such-mail", Map.of()), TO))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> renderer.render(Notification.of("event-open", Map.of("kind", "CONFERENCE")), TO))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> renderer.render(Notification.of("submission-returned",
                Map.of("kind", "NOPE", "ordinal", "1", "academicYear", "2026/2027", "reason", "x")), TO))
                .hasMessageContaining("message key is missing");
    }

    /** A new template needs a factory method and a case here; a factory needs its template. */
    @Test
    void every_template_renders_in_both_languages() throws IOException {
        List<Notification> all = List.of(open(), returned("x"),
                ActivityNotifications.deadlineExtended(7, ActivityKind.CONFERENCE, 2, "2026/2027",
                        LocalDateTime.of(2027, 3, 20, 12, 0), LocalDateTime.of(2027, 3, 27, 12, 0)));
        for (Notification n : all) {
            for (String locale : NotificationService.LOCALES) {
                assertThat(renderer.render(n.in(locale), TO).subject()).isNotBlank();
            }
        }
        try (Stream<Path> files = Files.list(Path.of("src/main/resources/templates/mail"))) {
            assertThat(files.map(f -> f.getFileName().toString().replace(".html", ""))
                    .filter(f -> !f.startsWith("_")).collect(Collectors.toSet()))
                    .isEqualTo(all.stream().map(Notification::template).collect(Collectors.toSet()));
        }
    }
}
