package mk.ukim.finki.phd.web.admission.candidate;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.repository.common.DocumentTypeRepository;
import mk.ukim.finki.phd.service.admission.CandidateApplicationService;
import mk.ukim.finki.phd.service.admission.CandidateApplicationService.StatusStep;
import mk.ukim.finki.phd.service.common.CallService;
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

import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.stringContainsInOrder;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * TX.4 — the status history timeline on the candidate's application detail, rendered through
 * the real template and the real message bundle. The rest of this controller is TX.5's.
 */
@WebMvcTest(CandidateApplicationController.class)
@Import(SecurityConfig.class)
@WithMockUser(username = "ana", roles = "CANDIDATE")
class CandidateApplicationControllerTest {

    @Autowired MockMvc mvc;

    @MockBean CurrentUser currentUser;
    @MockBean CandidateApplicationService service;
    @MockBean CallService calls;
    @MockBean DocumentTypeRepository documentTypes;
    @MockBean ErrorKeys errorKeys;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("ana");
    }

    private void applicationWithStatus(String status) {
        StudyProgram sp = new StudyProgram();
        sp.setCode("INF");
        sp.setName("Информатика");

        Call call = new Call();
        call.setAcademicYear("2026/2027");

        CallStudyProgram csp = new CallStudyProgram();
        csp.setCall(call);
        csp.setStudyProgram(sp);

        Application a = new Application();
        a.setId(1L);
        a.setApplicationCode("DRAFT".equals(status) ? null : "INF-2026-ABCDEF");
        a.setStatus(status);
        a.setCallStudyProgram(csp);

        given(service.myApplication(1L, "ana")).willReturn(a);
    }

    @Test
    void shows_every_step_in_order_with_date_actor_and_reason() throws Exception {
        applicationWithStatus("INELIGIBLE");
        // Midday UTC, so the rendered date is the same in any time zone the build runs in.
        given(service.statusHistory(1L, "ana")).willReturn(List.of(
                new StatusStep("DRAFT", "SUBMITTED", "CANDIDATE", null,
                        Instant.parse("2027-01-10T12:00:00Z")),
                new StatusStep("SUBMITTED", "UNDER_ADMINISTRATIVE_REVIEW", "ADMIN_OFFICE", null,
                        Instant.parse("2027-01-12T12:00:00Z")),
                new StatusStep("UNDER_ADMINISTRATIVE_REVIEW", "INELIGIBLE", "ADMIN_OFFICE",
                        "INCOMPLETE_DOCUMENTS", Instant.parse("2027-01-15T12:00:00Z"))));

        mvc.perform(get("/my/applications/1"))
                .andExpect(status().isOk())
                .andExpect(view().name("candidate/application-detail"))
                .andExpect(content().string(containsString("Историја на статусот")))
                .andExpect(content().string(stringContainsInOrder(
                        "class=\"timeline\"",
                        "Поднесена", "10.01.2027", "Кандидат",
                        "Административна проверка", "12.01.2027", "Служба",
                        "Не ги исполнува условите", "15.01.2027",
                        "некомплетна документација")));
    }

    @Test
    void a_draft_shows_no_timeline_because_nothing_has_happened_yet() throws Exception {
        applicationWithStatus("DRAFT");
        given(service.statusHistory(1L, "ana")).willReturn(List.of());

        mvc.perform(get("/my/applications/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Историја на статусот"))))
                .andExpect(content().string(not(containsString("class=\"timeline\""))));
    }
}
