package mk.ukim.finki.phd.web.progress;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.service.progress.AnnualReportService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

@WebMvcTest(AnnualReportController.class)
@Import(SecurityConfig.class)
class AnnualReportControllerTest {

    @Autowired MockMvc mvc;

    @MockBean AnnualReportService annualReports;
    @MockBean CurrentUser currentUser;
    @MockBean mk.ukim.finki.phd.service.progress.StudentStatusService studentStatuses;

    /**
     * "Submit for review" posts the same form as "Save changes" (annual/detail.html), so
     * what the student typed must be saved before it is submitted — not thrown away.
     */
    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void submit_saves_the_text_on_the_form_before_submitting() throws Exception {
        given(currentUser.requireUsername()).willReturn("ana");

        mvc.perform(post("/my/progress/7/submit").with(csrf())
                        .param("researchProgress", "typed, never saved"))
                .andExpect(redirectedUrl("/my/progress/7"));

        InOrder order = inOrder(annualReports);
        order.verify(annualReports).saveDraft(eq(7L),
                argThat(f -> "typed, never saved".equals(f.getResearchProgress())), eq("ana"));
        order.verify(annualReports).submit(eq(7L), any());
    }

    /** TX.22: a координатор reads and reviews only the reports of their own programmes. */
    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void the_coordinator_is_asked_for_by_name_and_a_report_of_another_programme_is_forbidden() throws Exception {
        given(currentUser.requireUsername()).willReturn("koordinator");
        given(currentUser.role()).willReturn(java.util.Optional.of(
                mk.ukim.finki.phd.model.enumerations.ActorRole.COORDINATOR));
        given(annualReports.reportForCoordinator(eq(7L), any(), any()))
                .willThrow(new org.springframework.security.access.AccessDeniedException("other programme"));

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/reports/7"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/reports"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
        org.mockito.BDDMockito.then(annualReports).should().reportsForCoordinator(null,
                mk.ukim.finki.phd.model.enumerations.ActorRole.COORDINATOR, "koordinator");
    }
}
