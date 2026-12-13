package mk.ukim.finki.phd.web.activities;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.CommissionStatus;
import mk.ukim.finki.phd.service.activities.CommissionService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.web.activities.commission.CommissionController;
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
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/** A42.3e: the commission screens. Who may do what is the service's; here, the gate and the wiring. */
@WebMvcTest(CommissionController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
@WithMockUser(username = "ana", roles = "MENTOR")
class CommissionControllerTest {

    @Autowired MockMvc mvc;

    @MockBean CommissionService service;
    @MockBean CurrentUser currentUser;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("ana");
        given(currentUser.role()).willReturn(Optional.of(ActorRole.MENTOR));
    }

    @Test
    void a_mentor_sees_the_list() throws Exception {
        given(service.overview(ActorRole.MENTOR, "ana")).willReturn(List.of(new CommissionService.OverviewRow(
                5L, "Марко Николов", "Труд", "СЕМ-1", "SEMINAR", "2098/2099", "INF", "ACCEPTED", null)));
        mvc.perform(get("/commissions")).andExpect(status().isOk()).andExpect(view().name("commissions/list"));
    }

    @Test
    void the_draft_shows_its_members_what_is_missing_and_the_allowed_step() throws Exception {
        given(service.view(5L, ActorRole.MENTOR, "ana")).willReturn(new CommissionService.View(
                5L, 9L, "Марко Николов", "Труд", "СЕМ-1", "SEMINAR", "2098/2099", "ACCEPTED",
                "Ана А", null, 7L, "DRAFT", null, null, null, null, null, null,
                List.of(new CommissionService.Member(20L, "Ана А", "MENTOR", true, false)),
                List.of("COUNT"), List.of(), List.of("PROPOSED"), false, true,
                List.of(new CommissionService.StaffOption(21L, "Борис Б", "MENTOR"))));
        mvc.perform(get("/commissions/submissions/5"))
                .andExpect(status().isOk())
                .andExpect(view().name("commissions/view"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.allOf(
                                org.hamcrest.Matchers.containsString("Борис Б"),
                                org.hamcrest.Matchers.containsString("name=\"to\" value=\"PROPOSED\""))));
    }

    @Test
    @WithMockUser(username = "student", roles = "CANDIDATE")
    void a_student_is_kept_out() throws Exception {
        mvc.perform(get("/commissions")).andExpect(status().isForbidden());
    }

    /** The URL rule: /commissions/** is MENTOR, COORDINATOR and SP_COUNCIL only (SecurityConfig). */
    @Test
    @WithMockUser(username = "strucen", roles = "DOCTORAL_BOARD")
    void a_board_member_is_kept_out_of_reads_and_writes() throws Exception {
        mvc.perform(get("/commissions")).andExpect(status().isForbidden());
        mvc.perform(get("/commissions/submissions/5")).andExpect(status().isForbidden());
        mvc.perform(post("/commissions/submissions/5/members").param("userId", "21").with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/commissions/submissions/5/step").param("to", "APPROVED").with(csrf()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void the_administrative_office_is_kept_out() throws Exception {
        mvc.perform(get("/commissions")).andExpect(status().isForbidden());
        mvc.perform(post("/commissions/submissions/5/members/21/remove").with(csrf())).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void a_coordinator_is_let_through_to_the_service() throws Exception {
        mvc.perform(get("/commissions")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void the_council_is_let_through_to_the_service() throws Exception {
        mvc.perform(get("/commissions")).andExpect(status().isOk());
    }

    @Test
    void a_proposal_goes_to_the_service_and_back_to_the_commission() throws Exception {
        mvc.perform(post("/commissions/submissions/5/step").param("to", "PROPOSED").with(csrf()))
                .andExpect(redirectedUrl("/commissions/submissions/5"))
                .andExpect(flash().attribute("noticeKey", "commission.notice.stepped.PROPOSED"));
        verify(service).step(5L, CommissionStatus.PROPOSED, null, ActorRole.MENTOR, "ana");
    }

    @Test
    void an_unmet_composition_rule_is_shown_by_its_key() throws Exception {
        willThrow(new IllegalStateException("commission.issue.MENTOR"))
                .given(service).step(eq(5L), any(), any(), any(), anyString());
        mvc.perform(post("/commissions/submissions/5/step").param("to", "PROPOSED").with(csrf()))
                .andExpect(flash().attribute("errorKey", "commission.issue.MENTOR"));
    }
}
