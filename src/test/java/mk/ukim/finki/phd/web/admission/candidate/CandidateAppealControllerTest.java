package mk.ukim.finki.phd.web.admission.candidate;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.admission.Appeal;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.service.admission.AppealService;
import mk.ukim.finki.phd.service.admission.CandidateApplicationService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.web.admission.candidate.CandidateAppealController;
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
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Renders the приговор screen for real — no database, but the actual Thymeleaf template and
 * the actual message bundle, which is what a service-level test cannot check.
 */
@WebMvcTest(CandidateAppealController.class)
@Import(SecurityConfig.class)
@WithMockUser(username = "ana", roles = "CANDIDATE")
class CandidateAppealControllerTest {

    @Autowired MockMvc mvc;

    @MockBean CurrentUser currentUser;
    @MockBean AppealService appeals;
    @MockBean CandidateApplicationService applications;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("ana");
        given(appeals.evidence(1L, "ana")).willReturn(List.of());
    }

    private void applicationWithStatus(String status) {
        StudyProgram sp = new StudyProgram();
        sp.setCode("INF");
        sp.setName("Информатика");

        Call call = new Call();
        call.setAcademicYear("2026/2027");
        call.setAppealDeadline(Instant.parse("2030-05-25T21:59:00Z"));

        CallStudyProgram csp = new CallStudyProgram();
        csp.setCall(call);
        csp.setStudyProgram(sp);

        Application a = new Application();
        a.setId(1L);
        a.setApplicationCode("INF-2026-ABCDEF");
        a.setStatus(status);
        a.setCallStudyProgram(csp);

        given(applications.myApplication(1L, "ana")).willReturn(a);
    }

    @Test
    void offers_the_form_when_the_outcome_is_appealable() throws Exception {
        applicationWithStatus("PRELIMINARY_REJECTED");
        given(appeals.myAppeal(1L, "ana")).willReturn(Optional.empty());

        mvc.perform(get("/my/applications/1/appeal"))
                .andExpect(status().isOk())
                .andExpect(view().name("candidate/appeal"))
                .andExpect(content().string(containsString("Поднеси приговор")))
                // the тип dropdown is rendered from appeal_type's four codes
                .andExpect(content().string(containsString("Исполнетост на условите")))
                .andExpect(content().string(containsString("Процедурална неправилност")))
                // the рок the конкурс sets, which is what V16 enforces
                .andExpect(content().string(containsString("25.05.2030")));
    }

    @Test
    void shows_the_filed_appeal_and_the_councils_ruling() throws Exception {
        applicationWithStatus("APPEAL_SUBMITTED");
        Appeal appeal = new Appeal();
        appeal.setAppealTypeCode("RANKING");
        appeal.setPreliminaryStatus("PRELIMINARY_REJECTED");
        appeal.setRationale("Просекот е пресметан погрешно.");
        appeal.setSubmittedAt(Instant.parse("2027-01-20T10:00:00Z"));
        appeal.setDecision("REJECTED");
        appeal.setDecisionRationale("Приговорот е неоснован.");
        appeal.setDecidedBy("sovet");
        appeal.setDecidedAt(Instant.parse("2027-02-01T10:00:00Z"));
        given(appeals.myAppeal(1L, "ana")).willReturn(Optional.of(appeal));

        mvc.perform(get("/my/applications/1/appeal"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Просекот е пресметан погрешно.")))
                .andExpect(content().string(containsString("Одбиен")))
                .andExpect(content().string(containsString("конечна")))
                // decided, so evidence can no longer be added (Art. 28(3))
                .andExpect(content().string(not(containsString("Додади прилог"))));
    }

    @Test
    void says_so_when_the_outcome_cannot_be_appealed() throws Exception {
        applicationWithStatus("SUBMITTED");
        given(appeals.myAppeal(1L, "ana")).willReturn(Optional.empty());

        mvc.perform(get("/my/applications/1/appeal"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("не е предвиден приговор")))
                .andExpect(content().string(not(containsString("Поднеси приговор"))));
    }
}
