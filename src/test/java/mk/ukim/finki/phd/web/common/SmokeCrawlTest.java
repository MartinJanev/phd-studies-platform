package mk.ukim.finki.phd.web.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Logs in as every demo account the {@code dev} seeder creates and follows every link the
 * pages offer, the way a person clicking through would. A link that leads to a 4xx or 5xx is
 * a defect — the screen offered something its own role cannot reach — and so is a rendered
 * {@code ??key??}, which is Thymeleaf's way of saying a message key is missing from a bundle.
 *
 * <p>This is the test that catches what the compiler cannot: a {@code T(...)} reference to a
 * moved enum, a template expression on a renamed property, a missing i18n key. All failures
 * are collected and reported together, so one run lists every broken screen.
 *
 * <p>Only GET links are followed. Forms (POST) are exercised by the per-controller tests.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Testcontainers
class SmokeCrawlTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    private static final Pattern HREF = Pattern.compile("href=\"(/[^\"#]*)\"");
    /** Links that are not screens: assets, auth, and the language switch (same page again). */
    private static final Pattern SKIP = Pattern.compile("^/(css|js|images|webjars)/|^/(login|logout)\\b|[?&]lang=");
    private static final int MAX_PAGES = 400;

    @Autowired MockMvc mvc;

    @Test
    void the_public_konkurs_reads_in_english_too() throws Exception {
        // Art. 20(1): the конкурс „треба да биде објавен и на англиски јазик“ (RC.19, V50).
        String en = mvc.perform(get("/open-calls").param("lang", "en"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String mk = mvc.perform(get("/open-calls").param("lang", "mk"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(en).contains("Grade point average in prior studies")
                .contains("Faculty of Computer Science and Engineering")
                .doesNotContain("Просечен успех од претходно завршеното образование");
        assertThat(mk).contains("Просечен успех од претходно завршеното образование");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ana", "sluzba", "koordinator", "sovet", "strucen", "mentor", "mentor2", "dekan", "admin", "student"})
    void every_linked_screen_renders(String username) throws Exception {
        MockHttpSession session = (MockHttpSession) mvc
                .perform(formLogin().user(username).password("lozinka"))
                .andReturn().getRequest().getSession();

        Set<String> seen = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>(List.of("/"));
        List<String> failures = new ArrayList<>();

        while (!queue.isEmpty() && seen.size() < MAX_PAGES) {
            String url = queue.poll();
            if (!seen.add(url)) continue;

            MvcResult r = mvc.perform(get(url).session(session)).andReturn();
            int status = r.getResponse().getStatus();
            if (status >= 300 && status < 400) {
                String to = r.getResponse().getRedirectedUrl();
                if (to != null && to.startsWith("/") && !SKIP.matcher(to).find()) queue.add(to);
                if (to != null && to.startsWith("/login")) failures.add(url + " → redirected to login");
                continue;
            }
            if (status >= 400) {
                failures.add(url + " → " + status);
                continue;
            }
            String type = r.getResponse().getContentType();
            if (type == null || !type.startsWith("text/html")) continue;

            String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
            if (body.contains("??")) failures.add(url + " → missing message key: " + firstMissingKey(body));

            Matcher m = HREF.matcher(body);
            while (m.find()) {
                String link = m.group(1).replace("&amp;", "&");
                if (!SKIP.matcher(link).find() && !seen.contains(link)) queue.add(link);
            }
        }

        assertThat(seen).as("the crawl reached at least the home page").isNotEmpty();
        assertThat(failures).as(username + " crawled " + seen.size() + " screens").isEmpty();
    }

    /**
     * The crawl follows links, so it never renders a flash message. This one has a parameter —
     * the new status, localised — and its expression is only evaluated when the notice shows.
     */
    @Test
    void the_admin_status_notice_names_the_status_in_the_user_s_language() throws Exception {
        MockHttpSession session = (MockHttpSession) mvc
                .perform(formLogin().user("admin").password("lozinka"))
                .andReturn().getRequest().getSession();

        String body = mvc.perform(get("/admin/applications").session(session)
                        .flashAttr("noticeKey", "admin.notice.statusChanged")
                        .flashAttr("noticeStatus", "ELIGIBLE"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).contains("Статусот е сменет на „Ги исполнува условите“.").doesNotContain("??");
    }

    private static String firstMissingKey(String body) {
        Matcher m = Pattern.compile("\\?\\?([^?<\\s]+)\\?\\?").matcher(body);
        return m.find() ? m.group(1) : "(unparsed)";
    }
}
