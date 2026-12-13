package mk.ukim.finki.phd.web.activities;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.service.activities.ActivityMailService;
import mk.ukim.finki.phd.service.activities.ActivityMailService.Delivery;
import mk.ukim.finki.phd.service.activities.ActivityMailService.MentorWithoutAccount;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.ISpringTemplateEngine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A42.8f: the screen and the event page's fragment, through the real templates and bundles. */
@WebMvcTest(ActivityMailController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
@WithMockUser(username = "koordinator", roles = "COORDINATOR")
class ActivityMailControllerTest {

    private static final String URL = "/activities/mentors-without-account";

    @Autowired MockMvc mvc;
    @Autowired ISpringTemplateEngine engine;

    @MockBean ActivityMailService mail;
    @MockBean CurrentUser currentUser;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("koordinator");
        given(currentUser.role()).willReturn(Optional.of(ActorRole.COORDINATOR));
    }

    private String page() throws Exception {
        return mvc.perform(get(URL)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    // ---- The page -------------------------------------------------------------------

    @Test
    void lists_each_mentor_with_the_reason_and_their_students() throws Exception {
        given(mail.mentorsWithoutAccount(ActorRole.COORDINATOR, "koordinator")).willReturn(List.of(
                new MentorWithoutAccount("д-р Петар Петров", "petar@example.mk", false, List.of("Ана А (INF)", "Вера В (INF)")),
                new MentorWithoutAccount("д-р Јана Јанева", "jana@example.mk", true, List.of("Горан Г (INF)"))));

        assertThat(page()).contains("д-р Петар Петров", "petar@example.mk", "Нема сметка", "Ана А (INF)", "Вера В (INF)")
                .contains("д-р Јана Јанева", "Сметката е деактивирана").doesNotContain("??");
    }

    @Test
    void says_so_when_everyone_has_an_account() throws Exception {
        given(mail.mentorsWithoutAccount(ActorRole.COORDINATOR, "koordinator")).willReturn(List.of());
        assertThat(page()).contains("Сите ментори на сегашните докторанди имаат активна сметка.").doesNotContain("<table");
    }

    @Test
    @WithMockUser(username = "mentor", roles = "MENTOR")
    void is_not_for_mentors() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isForbidden());
    }

    // ---- The fragment for the event page --------------------------------------------

    private String fragment(List<Delivery> deliveries, String locale) {
        return engine.process("activities/fragments", Set.of("deliveries"),
                new Context(Locale.forLanguageTag(locale), Map.of("deliveries", deliveries)));
    }

    @Test
    void the_fragment_counts_and_explains_every_status() {
        Instant at = Instant.parse("2027-03-01T11:00:00Z");
        String html = fragment(List.of(
                new Delivery("Ф", "f@example.mk", "event-open", "FAILED", 10, null, null),
                new Delivery("Н", null, "event-open", "NO_ADDRESS", 0, null, null),
                new Delivery("Ч", null, "event-open", "PENDING", 0, null, at),
                new Delivery("Р", "r@example.mk", "submission-returned", "PENDING", 2, null, at),
                new Delivery("И", "i@example.mk", "event-open", "SENT", 1, at, null)), "mk");

        assertThat(html).contains("Неуспешна: 1", "Нема адреса: 1", "Чека испраќање: 2", "Испратена: 1")
                .contains("Неуспешна, обиди: 10", "Неуспешни обиди: 2, следен обид: 01.03.2027", "Испратена, 01.03.2027")
                .contains("Отворени пријави", "Вратена пријава", "f@example.mk", "—").doesNotContain("??");
    }

    @Test
    void the_fragment_says_when_there_are_no_mails() {
        assertThat(fragment(List.of(), "en")).contains("There are no e-mails for this event.").doesNotContain("<table");
    }

    @Test
    void every_mail_template_has_a_name_in_the_list() throws IOException {
        try (Stream<Path> files = Files.list(Path.of("src/main/resources/templates/mail"))) {
            List<String> templates = files.map(f -> f.getFileName().toString().replace(".html", ""))
                    .filter(f -> !f.startsWith("_")).toList();
            assertThat(templates).isNotEmpty().allSatisfy(t -> assertThat(
                    fragment(List.of(new Delivery("А", null, t, "PENDING", 0, null, Instant.now())), "mk"))
                    .doesNotContain("??"));
        }
    }
}
