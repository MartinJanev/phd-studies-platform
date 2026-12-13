package mk.ukim.finki.phd.web.progress;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.progress.DoctoralAnnualReport;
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
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.inOrder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

    /** TX.22: a координатор reads only the reports of their own programmes. */
    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void the_coordinator_is_asked_for_by_name_and_a_report_of_another_programme_is_forbidden() throws Exception {
        given(currentUser.requireUsername()).willReturn("koordinator");
        given(currentUser.role()).willReturn(java.util.Optional.of(
                mk.ukim.finki.phd.model.enumerations.ActorRole.COORDINATOR));
        given(annualReports.reportForProgramme(eq(7L), any(), any()))
                .willThrow(new org.springframework.security.access.AccessDeniedException("other programme"));

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/reports/7"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/reports"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
        org.mockito.BDDMockito.then(annualReports).should().reportsForProgramme(null,
                mk.ukim.finki.phd.model.enumerations.ActorRole.COORDINATOR, "koordinator");
    }

    /** RC.7: the совет reaches the reports, and the decision is made under the acting role. */
    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void the_council_decides_under_its_own_role() throws Exception {
        given(currentUser.requireUsername()).willReturn("sovet");
        given(currentUser.role()).willReturn(java.util.Optional.of(ActorRole.SP_COUNCIL));

        mvc.perform(get("/reports")).andExpect(status().isOk());
        mvc.perform(post("/reports/7/review").with(csrf()).param("decision", "approve"))
                .andExpect(redirectedUrl("/reports/7"));

        then(annualReports).should().decide(7L, ActorRole.SP_COUNCIL, "sovet", true, null);
    }

    /** The decision form is shown to whoever the transition rows name, and to nobody else. */
    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void the_decision_form_is_shown_only_to_the_role_that_decides() throws Exception {
        given(currentUser.requireUsername()).willReturn("koordinator");
        given(currentUser.role()).willReturn(java.util.Optional.of(ActorRole.COORDINATOR));
        given(annualReports.reportForProgramme(eq(7L), any(), any())).willReturn(awaitingDecision());

        mvc.perform(get("/reports/7")).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/reports/7/review"))));

        given(annualReports.mayDecide(eq(7L), any(), any())).willReturn(true);
        mvc.perform(get("/reports/7")).andExpect(status().isOk())
                .andExpect(content().string(containsString("/reports/7/review")));
    }

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void a_role_with_no_part_in_the_reports_cannot_open_them() throws Exception {
        mvc.perform(get("/reports")).andExpect(status().isForbidden());
    }

    private static DoctoralAnnualReport awaitingDecision() {
        Candidate candidate = new Candidate();
        candidate.setFirstName("Ана");
        candidate.setLastName("А");
        StudyProgram programme = new StudyProgram();
        programme.setName("Информатика");
        CallStudyProgram offered = new CallStudyProgram();
        offered.setStudyProgram(programme);
        Application application = new Application();
        application.setCandidate(candidate);
        application.setCallStudyProgram(offered);
        DoctoralStudent student = new DoctoralStudent();
        student.setApplication(application);
        DoctoralAnnualReport report = new DoctoralAnnualReport();
        report.setId(7L);
        report.setStudent(student);
        report.setAcademicYear("2030/2031");
        report.setStatus("SUPERVISOR_APPROVED");
        return report;
    }
}
