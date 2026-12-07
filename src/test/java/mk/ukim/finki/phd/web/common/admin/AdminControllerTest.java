package mk.ukim.finki.phd.web.common.admin;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import mk.ukim.finki.phd.service.common.AdminService;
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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * The administration screen: every application, with the override to force a status. Rendered
 * through the real template and bundle, with the real {@link ErrorKeys} so a refusal maps to
 * the key a user would actually see.
 */
@WebMvcTest(AdminController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
@WithMockUser(username = "admin", roles = "SYSTEM_ADMIN")
class AdminControllerTest {

    @Autowired MockMvc mvc;

    @MockBean AdminService admin;
    @MockBean CurrentUser currentUser;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("admin");
    }

    // ---- the list -------------------------------------------------------------

    @Test
    void lists_every_application_with_candidate_programme_and_status() throws Exception {
        given(admin.allApplications()).willReturn(List.of(
                application(1L, "INF-2026-ABCDEF", "SUBMITTED"),
                application(2L, null, "DRAFT")));

        String html = mvc.perform(get("/admin/applications"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/applications"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("INF-2026-ABCDEF", "Ана Стојанова", "<td>INF</td>", "<td>Поднесена</td>");
        // a draft has no шифра yet, so the row falls back to its id
        assertThat(html).contains("<td>2</td>", "<td>Нацрт</td>");
        assertThat(html).contains("/admin/applications/1/status", "/admin/applications/1/delete",
                "/admin/applications/2/status");
    }

    @Test
    void the_status_dropdown_preselects_the_current_status_and_never_offers_draft() throws Exception {
        given(admin.allApplications()).willReturn(List.of(application(1L, "INF-2026-ABCDEF", "ELIGIBLE")));

        String html = mvc.perform(get("/admin/applications"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html).containsPattern(
                "<option value=\"ELIGIBLE\"\\s+selected=\"selected\">Ги исполнува условите</option>");
        assertThat(html.split("selected=\"selected\"", -1)).hasSize(2);
        // Art. 26(3): once a шифра is assigned there is no way back to a draft — the screen
        // says so in its note, and does not offer what the database would refuse.
        assertThat(html).doesNotContain("value=\"DRAFT\"");
        assertThat(html).contains("value=\"WITHDRAWN\"", "value=\"ENROLLED\"");
    }

    @Test
    void says_so_when_there_are_no_applications() throws Exception {
        given(admin.allApplications()).willReturn(List.of());

        mvc.perform(get("/admin/applications"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Нема пријави.")))
                .andExpect(content().string(not(containsString("<table"))));
    }

    // ---- forcing a status -----------------------------------------------------

    @Test
    void forcing_a_status_records_the_admin_and_the_note() throws Exception {
        mvc.perform(post("/admin/applications/1/status").with(csrf())
                        .param("status", "UNDER_ACADEMIC_REVIEW")
                        .param("note", "враќање по грешка"))
                .andExpect(redirectedUrl("/admin/applications"))
                .andExpect(flash().attribute("noticeKey", "admin.notice.statusChanged"))
                .andExpect(flash().attribute("noticeStatus", "UNDER_ACADEMIC_REVIEW"));

        // the actor is the logged-in account, so the override is visible in the audit trail
        then(admin).should().forceStatus(1L, ApplicationStatus.UNDER_ACADEMIC_REVIEW, "admin", "враќање по грешка");
    }

    @Test
    void the_note_is_optional() throws Exception {
        mvc.perform(post("/admin/applications/1/status").with(csrf()).param("status", "WITHDRAWN"))
                .andExpect(redirectedUrl("/admin/applications"));

        then(admin).should().forceStatus(1L, ApplicationStatus.WITHDRAWN, "admin", null);
    }

    @Test
    void the_confirmation_names_the_new_status_in_words() throws Exception {
        given(admin.allApplications()).willReturn(List.of());

        mvc.perform(get("/admin/applications")
                        .flashAttr("noticeKey", "admin.notice.statusChanged")
                        .flashAttr("noticeStatus", "ELIGIBLE"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Статусот е сменет на „Ги исполнува условите“.")));
    }

    /** The other guards (mentor capacity, documents, deadlines) still apply to an admin. */
    @Test
    void a_status_the_database_refuses_is_reported_without_the_databases_text() throws Exception {
        willThrow(new TransitionNotAllowedException("ERROR: illegal transition DRAFT -> ENROLLED", null))
                .given(admin).forceStatus(anyLong(), any(), any(), any());

        mvc.perform(post("/admin/applications/1/status").with(csrf()).param("status", "ENROLLED"))
                .andExpect(redirectedUrl("/admin/applications"))
                .andExpect(flash().attribute("errorKey", "admin.error.status"))
                .andExpect(flash().attributeCount(1));
    }

    @Test
    void a_status_that_does_not_exist_is_a_bad_request_and_changes_nothing() throws Exception {
        mvc.perform(post("/admin/applications/1/status").with(csrf()).param("status", "APPROVED"))
                .andExpect(status().isBadRequest());

        then(admin).should(never()).forceStatus(anyLong(), any(), any(), any());
    }

    // ---- editing and deleting -------------------------------------------------

    @Test
    void editing_saves_the_research_interest() throws Exception {
        mvc.perform(post("/admin/applications/1/edit").with(csrf())
                        .param("researchInterest", "Машинско учење"))
                .andExpect(redirectedUrl("/admin/applications"))
                .andExpect(flash().attribute("noticeKey", "admin.notice.saved"));

        then(admin).should().editApplication(1L, "Машинско учење");
    }

    @Test
    void deleting_removes_the_application() throws Exception {
        mvc.perform(post("/admin/applications/1/delete").with(csrf()))
                .andExpect(redirectedUrl("/admin/applications"))
                .andExpect(flash().attribute("noticeKey", "admin.notice.deleted"));

        then(admin).should().deleteApplication(1L);
    }

    @Test
    void a_delete_the_database_refuses_is_reported_not_thrown() throws Exception {
        willThrow(new IllegalStateException("ERROR: update or delete on table \"application\" violates ..."))
                .given(admin).deleteApplication(1L);

        mvc.perform(post("/admin/applications/1/delete").with(csrf()))
                .andExpect(redirectedUrl("/admin/applications"))
                .andExpect(flash().attribute("errorKey", "admin.error.delete"));
    }

    @Test
    void every_flashed_message_renders() throws Exception {
        given(admin.allApplications()).willReturn(List.of());

        mvc.perform(get("/admin/applications").flashAttr("noticeKey", "admin.notice.saved"))
                .andExpect(content().string(containsString("Зачувано.")));
        mvc.perform(get("/admin/applications").flashAttr("noticeKey", "admin.notice.deleted"))
                .andExpect(content().string(containsString("Пријавата е избришана.")));
        mvc.perform(get("/admin/applications").flashAttr("errorKey", "admin.error.status"))
                .andExpect(content().string(containsString("Статусот не може да се смени")));
        mvc.perform(get("/admin/applications").flashAttr("errorKey", "admin.error.delete"))
                .andExpect(content().string(containsString("Пријавата не може да се избрише.")));
    }

    // ---- the outer gate -------------------------------------------------------

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void no_other_role_reaches_the_override() throws Exception {
        mvc.perform(get("/admin/applications")).andExpect(status().isForbidden());
        mvc.perform(post("/admin/applications/1/status").with(csrf()).param("status", "ENROLLED"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/applications/1/delete").with(csrf()))
                .andExpect(status().isForbidden());

        then(admin).shouldHaveNoInteractions();
    }

    @Test
    void a_post_without_the_csrf_token_is_refused() throws Exception {
        mvc.perform(post("/admin/applications/1/delete")).andExpect(status().isForbidden());

        then(admin).shouldHaveNoInteractions();
    }

    // ---- fixtures -------------------------------------------------------------

    private static Application application(Long id, String code, String status) {
        Candidate c = new Candidate();
        c.setFirstName("Ана");
        c.setLastName("Стојанова");

        StudyProgram sp = new StudyProgram();
        sp.setCode("INF");
        sp.setName("Информатика");

        CallStudyProgram csp = new CallStudyProgram();
        csp.setStudyProgram(sp);

        Application a = new Application();
        a.setId(id);
        a.setApplicationCode(code);
        a.setStatus(status);
        a.setCandidate(c);
        a.setCallStudyProgram(csp);
        return a;
    }
}
