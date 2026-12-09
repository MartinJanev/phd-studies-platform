package mk.ukim.finki.phd.web.progress;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.progress.MentorReport;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.progress.MentorReportService;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** TX.21: the mentor's yearly report (Art. 47(1)) — written at /mentor, read by the совет alone. */
@WebMvcTest(MentorReportController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
class MentorReportControllerTest {

    @Autowired MockMvc mvc;

    @MockBean MentorReportService reports;
    @MockBean CurrentUser currentUser;

    @Test
    @WithMockUser(username = "mentor1", roles = "MENTOR")
    void submitting_saves_what_was_typed_then_files_it_with_the_council() throws Exception {
        given(currentUser.requireUsername()).willReturn("mentor1");
        MentorReport saved = mock(MentorReport.class);
        given(saved.getId()).willReturn(9L);
        given(reports.saveDraft("mentor1", 4L, "2025/2026", "Оценка.")).willReturn(saved);

        mvc.perform(post("/mentor/yearly-reports").with(csrf())
                        .param("studentId", "4").param("academicYear", "2025/2026")
                        .param("evaluation", "Оценка.").param("submit", "true"))
                .andExpect(redirectedUrl("/mentor/yearly-reports#student-4"))
                .andExpect(flash().attribute("noticeKey", "mentorReport.notice.submitted"));

        InOrder order = inOrder(reports);
        order.verify(reports).saveDraft("mentor1", 4L, "2025/2026", "Оценка.");
        order.verify(reports).submit("mentor1", 9L);
    }

    @Test
    @WithMockUser(username = "mentor1", roles = "MENTOR")
    void saving_a_draft_does_not_submit_it() throws Exception {
        given(currentUser.requireUsername()).willReturn("mentor1");
        given(reports.saveDraft(any(), any(), any(), any())).willReturn(mock(MentorReport.class));

        mvc.perform(post("/mentor/yearly-reports").with(csrf())
                        .param("studentId", "4").param("academicYear", "2025/2026").param("evaluation", "x"))
                .andExpect(flash().attribute("noticeKey", "mentorReport.notice.saved"));
        then(reports).should(never()).submit(anyString(), anyLong());
    }

    @Test
    @WithMockUser(username = "mentor1", roles = "MENTOR")
    void an_empty_report_is_refused_with_its_reason() throws Exception {
        given(currentUser.requireUsername()).willReturn("mentor1");
        given(reports.saveDraft(any(), any(), any(), any())).willReturn(mock(MentorReport.class));
        org.mockito.BDDMockito.willThrow(new IllegalStateException("mentorReport.error.empty"))
                .given(reports).submit(any(), any());

        mvc.perform(post("/mentor/yearly-reports").with(csrf())
                        .param("studentId", "4").param("academicYear", "2025/2026").param("submit", "true"))
                .andExpect(flash().attribute("errorKey", "mentorReport.error.empty"));
    }

    @Test
    @WithMockUser(username = "mentor1", roles = "MENTOR")
    void the_mentor_sees_each_student_with_a_form() throws Exception {
        given(currentUser.requireUsername()).willReturn("mentor1");
        given(currentUser.isMentor()).willReturn(true);
        given(reports.studentsFor("mentor1")).willReturn(List.of(student()));
        given(reports.reportsFor("mentor1")).willReturn(List.of());

        String html = mvc.perform(get("/mentor/yearly-reports"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(html)
                .contains("id=\"student-4\"")
                .contains("name=\"evaluation\"")
                .contains("M-004");
    }

    /** Art. 47(1) addresses the report to the совет — not the координатор, who has the rest of /council. */
    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void the_coordinator_does_not_read_the_mentors_reports() throws Exception {
        mvc.perform(get("/council/mentor-reports")).andExpect(status().isForbidden());
        mvc.perform(get("/council/mentor-reports/1")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "mentor1", roles = "MENTOR")
    void a_mentor_does_not_read_the_councils_list() throws Exception {
        mvc.perform(get("/council/mentor-reports")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void the_council_sees_which_students_have_no_report_for_the_year() throws Exception {
        given(reports.forCouncil("2025/2026")).willReturn(List.of(
                new MentorReportService.StudentReports(student(), List.of())));

        String html = mvc.perform(get("/council/mentor-reports").param("year", "2025/2026"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(html).contains("M-004").contains("class=\"missing\"");
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void a_malformed_year_is_explained_not_failed() throws Exception {
        given(reports.forCouncil("2025")).willThrow(new IllegalArgumentException("mentorReport.error.year"));
        mvc.perform(get("/council/mentor-reports").param("year", "2025"))
                .andExpect(status().isOk());
        then(reports).should().forCouncil(eq("2025"));
    }

    private static DoctoralStudent student() {
        var candidate = new mk.ukim.finki.phd.model.common.Candidate();
        candidate.setFirstName("Ana");
        candidate.setLastName("A");
        var programme = new mk.ukim.finki.phd.model.common.StudyProgram();
        programme.setName("Informatika");
        var csp = new mk.ukim.finki.phd.model.common.CallStudyProgram();
        csp.setStudyProgram(programme);
        var application = new mk.ukim.finki.phd.model.common.Application();
        application.setCandidate(candidate);
        application.setCallStudyProgram(csp);
        DoctoralStudent s = new DoctoralStudent();
        s.setId(4L);
        s.setApplication(application);
        s.setMatriculationNumber("M-004");
        return s;
    }
}
