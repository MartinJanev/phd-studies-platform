package mk.ukim.finki.phd.web.common;

import mk.ukim.finki.phd.model.enumerations.ActivitySubmissionStatus;
import mk.ukim.finki.phd.model.enumerations.CommissionStatus;
import mk.ukim.finki.phd.service.activities.CommissionService;
import mk.ukim.finki.phd.service.activities.ConferenceSessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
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

import static mk.ukim.finki.phd.model.enumerations.ActorRole.COORDINATOR;
import static mk.ukim.finki.phd.model.enumerations.ActorRole.DOCTORAL_BOARD;
import static mk.ukim.finki.phd.model.enumerations.ActorRole.MENTOR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
    @Autowired JdbcTemplate jdbc;
    @Autowired CommissionService commissions;
    @Autowired ConferenceSessionService sessions;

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

    @Test
    void home_notices_are_private_and_the_public_agenda_never_includes_an_open_submission() throws Exception {
        assertThat(home("student")).contains("КОНФ-1", "Семестар 1 · година 1", "/my/preparation", "Подготовка за КОНФ-1");
        assertThat(home("mentor")).contains("КОНФ-1", "Марко Николов", "Семестар 1 · година 1")
                .doesNotContain("/my/activities/", "Нацрт");
        for (String other : List.of("mentor2", "ana")) {
            assertThat(home(other)).doesNotContain("КОНФ-1", "Марко Николов");
        }
        assertThat(home("admin")).contains("/admin/coordinators", "/admin/calls", "/switch-role");
        for (String page : List.of("/", "/conferences")) {
            var response = mvc.perform(get(page)).andReturn().getResponse();
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsString(StandardCharsets.UTF_8))
                    .contains("/conferences").doesNotContain("Марко Николов", "КОНФ-1", "/admin/", "??");
        }
    }

    private MockHttpSession login(String username) throws Exception {
        return (MockHttpSession) mvc.perform(formLogin().user(username).password("lozinka"))
                .andReturn().getRequest().getSession();
    }

    @Test
    @Transactional
    void admin_can_change_the_demo_students_semester_and_the_change_is_recorded() throws Exception {
        MockHttpSession admin = login("admin");
        long id = jdbc.queryForObject("SELECT id FROM doctoral_student", Long.class);
        String path = "/students/" + id;
        assertThat(mvc.perform(get("/students").session(admin)).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).contains("За промена на семестарот").doesNotContain("#semester-form");
        mvc.perform(post("/switch-role").session(admin).with(csrf()).param("role", "SYSTEM_ADMIN"))
                .andExpect(status().is3xxRedirection());
        assertThat(mvc.perform(get("/students").session(admin)).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).contains(path + "#semester-form", "Промени семестар");
        assertThat(mvc.perform(get(path).session(admin)).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).contains("id=\"semester-form\"", path + "/semester");
        mvc.perform(post(path + "/semester").session(login("student")).with(csrf())
                .param("semester", "3").param("note", "Registration")).andExpect(status().isForbidden());
        mvc.perform(post(path + "/semester").session(admin).with(csrf())
                .param("semester", "3").param("note", "Registration")).andExpect(status().is3xxRedirection());
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM student_semester_change WHERE student_id=? AND from_semester=1
                  AND to_semester=3 AND actor_user='admin' AND actor_role='SYSTEM_ADMIN' AND note='Registration'
                """, Integer.class, id)).isOne();
        assertThat(home("student")).contains("Семестар 3 · година 2");
    }

    @Test
    @Transactional
    void first_semester_files_go_only_to_the_assigned_mentor_and_are_separate_from_konf1() throws Exception {
        MockHttpSession student = login("student");
        MockHttpSession mentor = login("mentor");
        MockHttpSession other = login("mentor2");
        String studentId = jdbc.queryForObject("SELECT id FROM doctoral_student", String.class);
        String mentorId = jdbc.queryForObject("SELECT mentor_id FROM app_user WHERE username='mentor'", String.class);
        String otherId = jdbc.queryForObject("SELECT mentor_id FROM app_user WHERE username='mentor2'", String.class);
        long event = jdbc.queryForObject("SELECT id FROM activity_event WHERE status='OPEN'", Long.class);
        String start = "/my/activities/events/" + event + "/start";
        assertThat(page("/my/activities", student)).contains("/my/preparation").doesNotContain(start);
        mvc.perform(post(start).session(student).with(csrf()).param("title", "Early"))
                .andExpect(flash().attribute("errorKey", "constraint.first_conference_semester_tg"));
        byte[] bytes = "%PDF-1.4".getBytes(StandardCharsets.UTF_8);
        var file = new MockMultipartFile("file", "literature.pdf", "application/pdf", bytes);
        mvc.perform(multipart("/my/preparation").file(file).session(student).with(csrf())
                        .param("studentId", studentId).param("mentorId", otherId))
                .andExpect(flash().attribute("errorKey", "constraint.preparation_share_tg"));
        mvc.perform(multipart("/my/preparation").file(file).session(student).with(csrf())
                        .param("studentId", studentId).param("mentorId", mentorId))
                .andExpect(flash().attribute("noticeKey", "prep.shared"));
        long id = jdbc.queryForObject("SELECT id FROM preparation_material", Long.class);
        assertThat(page("/my/preparation", student)).contains("literature.pdf", "/my/preparation/" + id);
        assertThat(page("/mentor/preparation", mentor)).contains("Марко Николов", "literature.pdf");
        assertThat(page("/mentor/preparation", other)).doesNotContain("literature.pdf");
        mvc.perform(get("/mentor/preparation/" + id).session(other)).andExpect(status().isForbidden());
        mvc.perform(get("/my/preparation/" + id).session(login("ana"))).andExpect(status().isForbidden());
        mvc.perform(get("/mentor/preparation/" + id).session(login("koordinator"))).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activity_submission", Integer.class)).isZero();

        MockHttpSession admin = login("admin");
        mvc.perform(post("/switch-role").session(admin).with(csrf()).param("role", "SYSTEM_ADMIN"));
        mvc.perform(post("/students/" + studentId + "/semester").session(admin).with(csrf())
                        .param("semester", "2").param("note", "Registration"))
                .andExpect(flash().attribute("noticeKey", "students.semester.saved"));
        assertThat(page("/my/preparation", student)).contains("literature.pdf").doesNotContain("name=\"file\"");
        assertThat(mvc.perform(get("/mentor/preparation/" + id).session(mentor)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray()).isEqualTo(bytes);
        assertThat(page("/my/activities", student)).contains(start);
        mvc.perform(post(start).session(student).with(csrf()).param("title", "New paper"))
                .andExpect(flash().attribute("noticeKey", "activities.my.notice.started"));
        long draft = jdbc.queryForObject("SELECT id FROM activity_submission", Long.class);
        mvc.perform(post("/my/activities/" + draft + "/submit").session(student).with(csrf()))
                .andExpect(flash().attribute("noticeKey", "activities.my.notice.submitted"));
        assertThat(page("/my/activities/" + draft, student)).contains("без прикачени документи")
                .doesNotContain("literature.pdf");
    }

    private String page(String path, MockHttpSession session) throws Exception {
        return mvc.perform(get(path).session(session)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String home(String username) throws Exception {
        return home(login(username));
    }

    private String home(MockHttpSession session) throws Exception {
        return mvc.perform(get("/").session(session)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void commission_links_follow_the_admins_acting_role() throws Exception {
        MockHttpSession session = login("admin");
        assertThat(home(session)).doesNotContain("/commissions");
        mvc.perform(get("/commissions").session(session)).andExpect(status().isForbidden());
        mvc.perform(get("/commissions/sessions").session(session)).andExpect(status().isForbidden());

        mvc.perform(post("/switch-role").session(session).with(csrf()).param("role", "DOCTORAL_BOARD"));
        assertThat(home(session)).contains("href=\"/commissions/sessions\"").doesNotContain("href=\"/commissions\"");

        mvc.perform(post("/switch-role").session(session).with(csrf()).param("role", "COORDINATOR"));
        assertThat(home(session)).contains("href=\"/commissions\"", "href=\"/commissions/sessions\"");
        mvc.perform(get("/commissions").session(session)).andExpect(status().isOk());
        mvc.perform(get("/commissions/sessions").session(session)).andExpect(status().isOk());
    }

    private String publicPage(String path) throws Exception {
        var response = mvc.perform(get(path).param("lang", "en")).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        String html = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(html).doesNotContain("??");
        return html;
    }

    @Test
    @Transactional
    void only_published_results_appear_and_only_as_rank_and_code() throws Exception {
        jdbc.update("UPDATE call SET status='ACTIVE' WHERE status='PUBLISHED'");
        jdbc.update("UPDATE call SET status='CLOSED' WHERE status='ACTIVE'");
        String code = jdbc.queryForObject("SELECT application_code FROM application WHERE status='ENROLLED'", String.class);
        for (String type : List.of("PRELIMINARY_ADMITTED", "FINAL")) {
            Long id = jdbc.queryForObject("""
                    INSERT INTO admission_list(call_study_program_id, list_type)
                    SELECT call_study_program_id, ? FROM application WHERE status='ENROLLED' RETURNING id
                    """, Long.class, type);
            jdbc.update("""
                    INSERT INTO admission_list_entry(admission_list_id, application_id, rank, note)
                    SELECT ?, id, 1, 'Private decision' FROM application WHERE status='ENROLLED'
                    """, id);
            if (type.equals("PRELIMINARY_ADMITTED")) {
                assertThat(publicPage("/")).doesNotContain(code);
            }
            jdbc.update("UPDATE admission_list SET published=true, published_at=now(), published_by='sovet' WHERE id=?", id);
        }
        assertThat(publicPage("/")).contains("Preliminary list of admitted candidates", "Final list of admitted candidates",
                        code, "<td>1</td>")
                .doesNotContain("Марко", "Николов", "Private decision", "marko@example.mk");
    }

    @Test
    @Transactional
    void published_agenda_is_public_and_spotlighted_in_the_last_ten_days() throws Exception {
        jdbc.execute("SET LOCAL app.actor_role='COORDINATOR'");
        jdbc.execute("SET LOCAL app.actor_user='koordinator'");
        jdbc.execute("SET LOCAL app.transition_note='Next semester'");
        jdbc.update("UPDATE doctoral_student SET current_semester=2");
        jdbc.update("""
                INSERT INTO activity_submission(doctoral_student_id, event_id, title)
                SELECT s.id, e.id, 'Преглед на литературата за графовски невронски мрежи'
                  FROM doctoral_student s CROSS JOIN activity_event e WHERE e.status='OPEN'
                """);
        jdbc.execute("SET LOCAL app.actor_role='CANDIDATE'");
        jdbc.execute("SET LOCAL app.actor_user='student'");
        jdbc.update("UPDATE activity_submission SET status='SUBMITTED' WHERE status='DRAFT'");
        jdbc.execute("SET LOCAL app.actor_role='COORDINATOR'");
        jdbc.execute("SET LOCAL app.actor_user='koordinator'");
        long submission = jdbc.queryForObject("""
                UPDATE activity_submission SET status='ACCEPTED', agenda_position=1
                 WHERE status='SUBMITTED' RETURNING id
                """, Long.class);
        long event = jdbc.queryForObject("SELECT event_id FROM activity_submission WHERE id=?", Long.class, submission);
        jdbc.update("UPDATE activity_event SET status='CLOSED' WHERE id=?", event);
        jdbc.update("""
                UPDATE activity_event SET status='SCHEDULED', held_on=now()+interval '12 days',
                       venue='Hall A', school_representative_id=(SELECT id FROM app_user WHERE username='strucen')
                 WHERE id=?
                """, event);
        assertThat(publicPage("/conferences")).doesNotContain("Hall A", "Марко");
        jdbc.update("UPDATE activity_event SET status='PUBLISHED' WHERE id=?", event);
        assertThat(publicPage("/conferences")).contains("Hall A", "Марко Николов", "Преглед на литературата")
                .doesNotContain("marko@example.mk", "КНИ-", "/my/activities/");
        assertThat(publicPage("/")).doesNotContain("Hall A");
        assertThat(home("student")).contains("/conferences#conference-");
        assertThat(home("mentor")).contains("/conferences#conference-");
        assertThat(home("mentor2")).doesNotContain("/conferences#conference-");
        jdbc.update("UPDATE activity_event SET held_on=now()+interval '8 days' WHERE id=?", event);
        assertThat(publicPage("/")).contains("Hall A", "Марко Николов", "Преглед на литературата");
        holdConference(event, submission);
        assertThat(publicPage("/")).doesNotContain("Hall A");
        assertThat(publicPage("/conferences")).contains("Hall A", "Марко Николов");
        MockHttpSession admin = login("admin");
        for (String path : List.of("/activities/events/" + event, "/activities/events/" + event + "/intake")) {
            var response = mvc.perform(get(path).session(admin)).andExpect(status().isOk()).andReturn().getResponse();
            assertThat(response.getContentAsString(StandardCharsets.UTF_8)).doesNotContain("/commissions");
        }
        sessions.sign(event, submission, 1, MENTOR, "mentor");
        sessions.sign(event, submission, 1, DOCTORAL_BOARD, "strucen");
        sessions.sign(event, submission, 1, COORDINATOR, "koordinator");
        jdbc.update("UPDATE activity_event SET status='ARCHIVED' WHERE id=?", event);
        assertThat(publicPage("/conferences")).doesNotContain("Hall A", "Марко");
    }

    private void holdConference(long event, long submission) {
        // Simulate elapsed time without treating it as a last-minute reschedule (V70).
        jdbc.execute("ALTER TABLE activity_event DISABLE TRIGGER activity_event_notice_tg");
        jdbc.update("UPDATE activity_event SET held_on=now()-interval '1 hour' WHERE id=?", event);
        jdbc.execute("ALTER TABLE activity_event ENABLE TRIGGER activity_event_notice_tg");

        commissions.create(submission, COORDINATOR, "koordinator");
        for (String member : List.of("mentor", "koordinator", "strucen")) {
            Long user = jdbc.queryForObject("SELECT id FROM app_user WHERE username=?", Long.class, member);
            commissions.addMember(submission, user, COORDINATOR, "koordinator");
        }
        commissions.step(submission, CommissionStatus.APPROVED, null, COORDINATOR, "koordinator");
        sessions.record(event, submission, ActivitySubmissionStatus.PASSED, null, null, MENTOR, "mentor");
        sessions.markHeld(event, COORDINATOR, "koordinator");
    }

    @Test
    @Transactional
    void seminar_deadline_is_public_but_the_personal_reminder_follows_the_recorded_semester() throws Exception {
        jdbc.execute("SET LOCAL app.actor_role='COORDINATOR'");
        jdbc.execute("SET LOCAL app.actor_user='koordinator'");
        jdbc.execute("SET LOCAL app.transition_note='Next semester'");
        jdbc.update("UPDATE activity_event SET status='OPEN', submission_deadline=now()+interval '2 days' WHERE status='DRAFT'");
        assertThat(publicPage("/")).contains("Registration open for doctoral seminar СЕМ-1").doesNotContain("Марко");
        assertThat(home("student")).containsOnlyOnce("СЕМ-1");
        jdbc.update("UPDATE doctoral_student SET current_semester=3");
        assertThat(home("student")).contains("Семестар 3 · година 2", "СЕМ-1 ·", " · СЕМ-1 ·");
        assertThat(home("mentor")).contains(" · СЕМ-1 ·");
        // The deadline passes. Moving it back is no organiser's step (V83 only extends), so the guards are off for it.
        jdbc.execute("SET LOCAL session_replication_role = replica");
        jdbc.update("UPDATE activity_event SET submission_deadline=now()-interval '1 minute' WHERE status='OPEN'");
        jdbc.execute("SET LOCAL session_replication_role = origin");
        assertThat(home("mentor")).doesNotContain("СЕМ-1", "КОНФ-1");
        assertThat(publicPage("/")).doesNotContain("СЕМ-1");

        // A seminar may be announced less than seven days in advance.
        jdbc.update("""
                UPDATE activity_event SET status='CLOSED'
                 WHERE definition_id IN (SELECT id FROM activity_definition WHERE kind='SEMINAR')
                """);
        jdbc.update("""
                UPDATE activity_event SET status='SCHEDULED', held_on=now()+interval '2 days',
                       venue='Seminar room', school_representative_id=(SELECT id FROM app_user WHERE username='strucen')
                 WHERE status='CLOSED'
                """);
        assertThat(publicPage("/")).doesNotContain("Seminar room");
        jdbc.update("UPDATE activity_event SET status='PUBLISHED' WHERE status='SCHEDULED'");
        assertThat(publicPage("/")).contains("Doctoral seminar СЕМ-1 announced", "Seminar room");
        assertThat(publicPage("/conferences")).doesNotContain("Seminar room");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ana", "sluzba", "koordinator", "sovet", "strucen", "mentor", "mentor2", "dekan", "admin", "student"})
    void every_linked_screen_renders(String username) throws Exception {
        MockHttpSession session = login(username);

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
        MockHttpSession session = login("admin");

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
