package mk.ukim.finki.phd.web.common.admin;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallCorrection;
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
import java.util.Map;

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

    // ---- TX.8: undoing an enrollment ------------------------------------------

    @Test
    void only_an_enrolled_application_with_a_dossier_offers_the_undo() throws Exception {
        given(admin.allApplications()).willReturn(List.of(
                application(1L, "INF-2026-AAAAAA", "ENROLLED"),
                application(2L, "INF-2026-BBBBBB", "ENROLLED"),      // forced there, no досие
                application(3L, "INF-2026-CCCCCC", "FINAL_ACCEPTED")));
        given(admin.matriculationNumbers()).willReturn(Map.of(1L, "M-2030-777"));

        String html = mvc.perform(get("/admin/applications")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("матичен број M-2030-777")
                .contains("id=\"undo-1\"").contains("action=\"/admin/applications/1/undo-enrollment\"")
                .doesNotContain("id=\"undo-2\"").doesNotContain("id=\"undo-3\"");
        assertThat(html).containsPattern("name=\"reason\"[^>]*required");
    }

    @Test
    void undoing_an_enrollment_records_the_admin_and_the_reason() throws Exception {
        mvc.perform(post("/admin/applications/1/undo-enrollment").with(csrf()).param("reason", "wrong candidate"))
                .andExpect(redirectedUrl("/admin/applications"))
                .andExpect(flash().attribute("noticeKey", "admin.undo.notice.done"));

        then(admin).should().undoEnrollment(1L, "admin", "wrong candidate");
    }

    @Test
    void every_way_an_undo_can_fail_gets_its_own_message() throws Exception {
        given(admin.allApplications()).willReturn(List.of());
        for (String key : List.of("admin.undo.error.reason", "admin.undo.error.notEnrolled",
                "admin.undo.error.hasReports")) {
            willThrow(new IllegalStateException(key)).given(admin).undoEnrollment(any(), any(), any());
            mvc.perform(post("/admin/applications/1/undo-enrollment").with(csrf()).param("reason", "x"))
                    .andExpect(flash().attribute("errorKey", key));
        }
        // Anything else — the database's own text never reaches the screen.
        willThrow(new RuntimeException("ERROR: something internal")).given(admin).undoEnrollment(any(), any(), any());
        mvc.perform(post("/admin/applications/1/undo-enrollment").with(csrf()).param("reason", "x"))
                .andExpect(flash().attribute("errorKey", "admin.undo.error.failed"));

        for (var e : Map.of(
                "admin.undo.notice.done", "Запишувањето е поништено.",
                "admin.undo.error.failed", "Запишувањето не може да се поништи.",
                "admin.undo.error.reason", "Причината е задолжителна.",
                "admin.undo.error.notEnrolled", "Пријавата не е запишана",
                "admin.undo.error.hasReports", "годишни извештаи",
                "admin.error.enrolledHasDossier", "Поништи запишување").entrySet()) {
            String attr = e.getKey().contains("notice") ? "noticeKey" : "errorKey";
            mvc.perform(get("/admin/applications").flashAttr(attr, e.getKey()))
                    .andExpect(content().string(containsString(e.getValue())));
        }
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void the_coordinator_cannot_undo_an_enrollment() throws Exception {
        mvc.perform(post("/admin/applications/1/undo-enrollment").with(csrf()).param("reason", "x"))
                .andExpect(status().isForbidden());

        then(admin).shouldHaveNoInteractions();
    }

    // ---- TX.6: correcting a конкурс ------------------------------------------

    @Test
    void the_applications_screen_links_to_the_calls_screen() throws Exception {
        given(admin.allApplications()).willReturn(List.of());

        mvc.perform(get("/admin/applications"))
                .andExpect(content().string(containsString("href=\"/admin/calls\"")));
    }

    @Test
    void lists_every_call_whatever_its_status_with_its_text_ready_to_correct() throws Exception {
        given(admin.allCalls()).willReturn(List.of(call(1L, "2030/2031", "PUBLISHED"), call(2L, "2031/2032", "DRAFT")));
        given(admin.callCorrections()).willReturn(List.of());

        String html = mvc.perform(get("/admin/calls"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/calls"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("<td>2030/2031</td>", "<td>Објавен</td>", "<td>2031/2032</td>", "<td>Нацрт</td>");
        assertThat(html).contains("action=\"/admin/calls/1\"", "action=\"/admin/calls/2\"");
        // the dialog comes back filled in with what the конкурс says now
        assertThat(html).contains("value=\"Конкурс 2030/2031\"", "value=\"Call 2030/2031\"",
                "value=\"ФИНКИ, УКИМ\"", ">Просек 60%, интерес 40%.</textarea>");
        assertThat(html).contains("Сè уште нема корекции.");
        // text only: the рокови, the year and the status are not this screen's to change
        assertThat(html).doesNotContain("name=\"submissionDeadline\"", "name=\"academicYear\"", "name=\"status\"");
    }

    /** V15: a published конкурс must state its criteria, so the form asks before the database refuses. */
    @Test
    void the_selection_criteria_are_required_in_the_form_only_once_the_call_is_published() throws Exception {
        given(admin.allCalls()).willReturn(List.of(call(1L, "2030/2031", "PUBLISHED"), call(2L, "2031/2032", "DRAFT")));
        given(admin.callCorrections()).willReturn(List.of());

        String html = mvc.perform(get("/admin/calls")).andReturn().getResponse().getContentAsString();

        assertThat(html).containsPattern("<textarea id=\"s1\" name=\"selectionCriteria\" rows=\"3\"\\s+required=\"required\">");
        assertThat(html).containsPattern("<textarea id=\"s2\" name=\"selectionCriteria\" rows=\"3\">");
    }

    @Test
    void shows_what_each_correction_replaced_and_who_made_it() throws Exception {
        Call published = call(1L, "2030/2031", "PUBLISHED");
        given(admin.allCalls()).willReturn(List.of(published));
        given(admin.callCorrections()).willReturn(List.of(
                new CallCorrection(published, "name", "Конкурз", "Конкурс 2030/2031", "admin"),
                new CallCorrection(published, "otherElements", null, "Пријавите се електронски.", "admin")));

        mvc.perform(get("/admin/calls"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.stringContainsInOrder(
                        "Запишани корекции",
                        "2030/2031", "(Објавен)", "<td>Назив</td>", "Конкурз", "Конкурс 2030/2031", "<td>admin</td>",
                        "<td>Други елементи</td>", "—", "Пријавите се електронски.")));
    }

    @Test
    void correcting_a_call_records_the_admin_as_the_one_who_did_it() throws Exception {
        mvc.perform(post("/admin/calls/1").with(csrf())
                        .param("name", "Конкурс 2030/2031")
                        .param("nameEn", "Call 2030/2031")
                        .param("organizerUnit", "ФИНКИ, УКИМ")
                        .param("selectionCriteria", "Просек 60%, интерес 40%.")
                        .param("otherElements", ""))
                .andExpect(redirectedUrl("/admin/calls"))
                .andExpect(flash().attribute("noticeKey", "admin.calls.notice.saved"));

        // the actor is the logged-in account, never a form field
        then(admin).should().correctCall(1L, new AdminService.CallText("Конкурс 2030/2031", "Call 2030/2031",
                "ФИНКИ, УКИМ", "Просек 60%, интерес 40%.", ""), "admin");
    }

    @Test
    void a_correction_the_database_refuses_says_which_rule_refused_it() throws Exception {
        willThrow(new org.springframework.dao.DataIntegrityViolationException(
                "ERROR: new row for relation \"call\" violates check constraint \"call_selection_criteria_required_ck\""))
                .given(admin).correctCall(anyLong(), any(), any());

        mvc.perform(post("/admin/calls/1").with(csrf())
                        .param("name", "Конкурс").param("organizerUnit", "ФИНКИ"))
                .andExpect(redirectedUrl("/admin/calls"))
                .andExpect(flash().attribute("errorKey", "constraint.call_selection_criteria_required_ck"));
    }

    // ---- TX.11: stepping a конкурс back --------------------------------------

    @Test
    void only_a_closed_or_archived_call_is_offered_a_step_back() throws Exception {
        given(admin.allCalls()).willReturn(List.of(call(1L, "2030/2031", "ARCHIVED"), call(2L, "2031/2032", "ACTIVE")));
        given(admin.callStepBackTarget("ARCHIVED")).willReturn("CLOSED");

        String html = mvc.perform(get("/admin/calls")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("action=\"/admin/calls/1/step-back\"")
                .doesNotContain("action=\"/admin/calls/2/step-back\"");
        // the dialog names both ends of the step, and a reason is required in the form too
        assertThat(html).containsPattern("(?s)call-back-1.*<strong>Архивиран</strong>\\s*→\\s*<strong>Затворен</strong>");
        assertThat(html).containsPattern("<textarea id=\"r1\" name=\"reason\" rows=\"2\" required");
    }

    @Test
    void stepping_back_records_the_admin_and_the_reason() throws Exception {
        mvc.perform(post("/admin/calls/1/step-back").with(csrf()).param("reason", "архивиран по грешка"))
                .andExpect(redirectedUrl("/admin/calls"))
                .andExpect(flash().attribute("noticeKey", "admin.calls.stepBack.notice"));

        then(admin).should().stepCallBack(1L, "admin", "архивиран по грешка");
    }

    @Test
    void a_refused_step_back_says_why() throws Exception {
        willThrow(new IllegalStateException("admin.calls.stepBack.error.notReversible"))
                .given(admin).stepCallBack(anyLong(), any(), any());

        mvc.perform(post("/admin/calls/1/step-back").with(csrf()).param("reason", "причина"))
                .andExpect(flash().attribute("errorKey", "admin.calls.stepBack.error.notReversible"));
    }

    @Test
    void a_blank_name_and_an_unexpected_failure_each_get_a_message() throws Exception {
        willThrow(new IllegalArgumentException("admin.calls.error.required"))
                .given(admin).correctCall(anyLong(), any(), any());
        mvc.perform(post("/admin/calls/1").with(csrf()).param("name", " ").param("organizerUnit", "ФИНКИ"))
                .andExpect(flash().attribute("errorKey", "admin.calls.error.required"));

        willThrow(new IllegalStateException("ERROR: something the database said"))
                .given(admin).correctCall(anyLong(), any(), any());
        mvc.perform(post("/admin/calls/1").with(csrf()).param("name", "Конкурс").param("organizerUnit", "ФИНКИ"))
                .andExpect(flash().attribute("errorKey", "admin.calls.error.save"));
    }

    @Test
    void every_message_the_calls_screen_can_flash_renders() throws Exception {
        given(admin.allCalls()).willReturn(List.of());
        given(admin.callCorrections()).willReturn(List.of());

        mvc.perform(get("/admin/calls").flashAttr("noticeKey", "admin.calls.notice.saved"))
                .andExpect(content().string(containsString("Корекцијата е зачувана.")));
        mvc.perform(get("/admin/calls").flashAttr("errorKey", "admin.calls.error.save"))
                .andExpect(content().string(containsString("Корекцијата не може да се зачува.")));
        mvc.perform(get("/admin/calls").flashAttr("errorKey", "admin.calls.error.required"))
                .andExpect(content().string(containsString("Називот и организаторот се задолжителни.")));
        mvc.perform(get("/admin/calls").flashAttr("errorKey", "constraint.call_selection_criteria_required_ck"))
                .andExpect(content().string(containsString("Објавен конкурс мора да има критериуми за селекција")));
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void the_coordinator_cannot_correct_a_call_through_the_admin_screen() throws Exception {
        // their own screen is /calls, which is DRAFT-only on purpose (open question #3)
        mvc.perform(get("/admin/calls")).andExpect(status().isForbidden());
        mvc.perform(post("/admin/calls/1").with(csrf()).param("name", "x").param("organizerUnit", "y"))
                .andExpect(status().isForbidden());

        then(admin).shouldHaveNoInteractions();
    }

    // ---- координатори и студиски програми (TX.9) ------------------------------

    @Test
    void the_coordinators_screen_shows_who_has_which_programme_and_who_has_none() throws Exception {
        StudyProgram inf = programme(1L, "Информатика");
        StudyProgram kni = programme(2L, "Компјутерски науки и инженерство");
        mk.ukim.finki.phd.model.common.AppUser assigned = coordinator(7L, "koordinator", "Координатор Еден");
        mk.ukim.finki.phd.model.common.AppUser unassigned = coordinator(8L, "nov", "Координатор Два");
        given(admin.allStudyProgrammes()).willReturn(List.of(inf, kni));
        given(admin.programmeAssignments()).willReturn(List.of(
                new AdminService.ProgrammeAssignments(assigned, List.of(
                        new mk.ukim.finki.phd.model.common.AppUserStudyProgram(assigned, inf, "admin"))),
                new AdminService.ProgrammeAssignments(unassigned, List.of())));

        String html = mvc.perform(get("/admin/coordinators"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/coordinators"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("Координатор Еден", "Координатор Два", "(доделил admin,");
        // the one programme held can be taken away; the one not held can be given
        assertThat(html).contains("/admin/coordinators/7/unassign", "/admin/coordinators/7/assign");
        // with nothing assigned the account can act on nothing (V36) — the screen says so
        assertThat(html).contains("Нема доделена студиска програма");
        assertThat(html).doesNotContain("/admin/coordinators/8/unassign").doesNotContain("??");
    }

    @Test
    void assigning_a_programme_records_the_admin_who_granted_it() throws Exception {
        mvc.perform(post("/admin/coordinators/7/assign").with(csrf()).param("studyProgramId", "2"))
                .andExpect(redirectedUrl("/admin/coordinators"))
                .andExpect(flash().attribute("noticeKey", "admin.coordinators.notice.assigned"));

        then(admin).should().assignProgramme(7L, 2L, "admin");
    }

    @Test
    void a_refused_assignment_is_a_message_not_a_stack_trace() throws Exception {
        // V36 refuses an account whose role is not bound to a programme.
        willThrow(new org.springframework.dao.DataIntegrityViolationException("only an account whose role ..."))
                .given(admin).assignProgramme(anyLong(), anyLong(), any());

        mvc.perform(post("/admin/coordinators/7/assign").with(csrf()).param("studyProgramId", "2"))
                .andExpect(redirectedUrl("/admin/coordinators"))
                .andExpect(flash().attribute("errorKey", "admin.coordinators.error.assign"));
    }

    @Test
    void removing_a_programme_takes_it_away() throws Exception {
        mvc.perform(post("/admin/coordinators/7/unassign").with(csrf()).param("studyProgramId", "1"))
                .andExpect(redirectedUrl("/admin/coordinators"))
                .andExpect(flash().attribute("noticeKey", "admin.coordinators.notice.removed"));

        then(admin).should().unassignProgramme(7L, 1L);
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void a_coordinator_cannot_assign_themselves_a_programme() throws Exception {
        mvc.perform(get("/admin/coordinators")).andExpect(status().isForbidden());
        mvc.perform(post("/admin/coordinators/7/assign").with(csrf()).param("studyProgramId", "2"))
                .andExpect(status().isForbidden());

        then(admin).shouldHaveNoInteractions();
    }

    private static StudyProgram programme(Long id, String name) {
        StudyProgram sp = new StudyProgram();
        sp.setId(id);
        sp.setName(name);
        return sp;
    }

    private static mk.ukim.finki.phd.model.common.AppUser coordinator(Long id, String username, String fullName) {
        mk.ukim.finki.phd.model.common.AppUser u = new mk.ukim.finki.phd.model.common.AppUser();
        u.setId(id);
        u.setUsername(username);
        u.setFullName(fullName);
        u.setRole("COORDINATOR");
        return u;
    }

    private static Call call(Long id, String year, String status) {
        Call c = new Call();
        c.setId(id);
        c.setAcademicYear(year);
        c.setName("Конкурс " + year);
        c.setNameEn("Call " + year);
        c.setStatus(status);
        c.setOrganizerUnit("ФИНКИ, УКИМ");
        c.setSelectionCriteria("Просек 60%, интерес 40%.");
        return c;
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

    // ---- TX.10: withdrawing the совет's decision ------------------------------

    @Test
    void only_a_decided_application_without_a_dossier_offers_the_reopen() throws Exception {
        Application decided = application(1L, "INF-2026-AAAAAA", "ELIGIBLE");
        decided.setEligibilityOutcome("ELIGIBLE");
        Application enrolled = application(2L, "INF-2026-BBBBBB", "ENROLLED");
        enrolled.setEligibilityOutcome("ELIGIBLE");
        given(admin.allApplications()).willReturn(List.of(decided, enrolled,
                application(3L, "INF-2026-CCCCCC", "UNDER_ACADEMIC_REVIEW")));
        given(admin.matriculationNumbers()).willReturn(Map.of(2L, "M-2030-777"));

        String html = mvc.perform(get("/admin/applications")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("id=\"reopen-1\"").contains("action=\"/admin/applications/1/reopen-review\"")
                .contains("ги исполнува условите")
                .doesNotContain("id=\"reopen-2\"").doesNotContain("id=\"reopen-3\"")
                .doesNotContain("??");
    }

    @Test
    void reopening_the_academic_review_records_the_admin_and_the_reason() throws Exception {
        mvc.perform(post("/admin/applications/1/reopen-review").with(csrf()).param("reason", "wrong transcript"))
                .andExpect(redirectedUrl("/admin/applications"))
                .andExpect(flash().attribute("noticeKey", "admin.reopen.notice.done"));

        then(admin).should().reopenAcademicReview(1L, "admin", "wrong transcript");
    }

    @Test
    void every_refusal_that_keeps_the_status_and_its_records_together_gets_its_own_message() throws Exception {
        given(admin.allApplications()).willReturn(List.of());
        for (String key : List.of("admin.reopen.error.reason", "admin.reopen.error.notDecided",
                "admin.error.enrolledHasDossier")) {
            willThrow(new IllegalStateException(key)).given(admin).reopenAcademicReview(any(), any(), any());
            mvc.perform(post("/admin/applications/1/reopen-review").with(csrf()).param("reason", "x"))
                    .andExpect(flash().attribute("errorKey", key));
        }
        // What V38 says at COMMIT never reaches the screen as text.
        willThrow(new RuntimeException("ERROR: application 1 is SUBMITTED but still carries the academic decision"))
                .given(admin).reopenAcademicReview(any(), any(), any());
        mvc.perform(post("/admin/applications/1/reopen-review").with(csrf()).param("reason", "x"))
                .andExpect(flash().attribute("errorKey", "admin.reopen.error.failed"));

        for (String key : List.of("admin.error.decidedNeedsReopen", "admin.error.outcomeDisagrees",
                "admin.error.enrollNeedsDossier")) {
            willThrow(new IllegalStateException(key)).given(admin).forceStatus(any(), any(), any(), any());
            mvc.perform(post("/admin/applications/1/status").with(csrf()).param("status", "ELIGIBLE"))
                    .andExpect(flash().attribute("errorKey", key));
        }
        for (String key : List.of("admin.error.decidedNeedsReopen", "admin.error.outcomeDisagrees",
                "admin.error.enrollNeedsDossier", "admin.reopen.error.failed", "admin.reopen.error.reason",
                "admin.reopen.error.notDecided")) {
            String html = mvc.perform(get("/admin/applications").flashAttr("errorKey", key))
                    .andReturn().getResponse().getContentAsString();
            assertThat(html).as(key).doesNotContain("??");
        }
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
