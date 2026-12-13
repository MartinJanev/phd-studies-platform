package mk.ukim.finki.phd.web.enrollment.mentor;

import mk.ukim.finki.phd.web.common.ErrorKeys;
import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.common.Mentor;
import mk.ukim.finki.phd.model.admission.MentorConsent;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.model.enrollment.CrossProgrammeReview;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.admission.MentorService;
import mk.ukim.finki.phd.service.enrollment.SubjectEnrolmentService;
import mk.ukim.finki.phd.subjects.SelectionRules;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The mentor's consent screen (TX.7): grouped by what is owed, stage derived, consents per candidate. */
@WebMvcTest(MentorController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
class MentorControllerTest {

    @Autowired MockMvc mvc;

    @MockBean MentorService mentors;
    @MockBean SubjectEnrolmentService subjects;
    @MockBean CurrentUser currentUser;

    @Test
    @WithMockUser(username = "mentor", roles = "MENTOR")
    void a_candidate_still_owed_an_answer_is_listed_apart_from_those_already_decided() throws Exception {
        Application waiting = application(1L, "INF-0001", "Ана", "SUBMITTED");
        Application answered = application(2L, "INF-0002", "Христина", "SUBMITTED");
        given(mentors.candidatesFor("mentor")).willReturn(List.of(waiting, answered));
        given(mentors.consentsFor("mentor")).willReturn(List.of(
                consent(answered, "INITIAL", true, "2026-05-02T10:00:00Z")));

        String html = page();
        String awaiting = between(html, "id=\"awaiting\"", "id=\"decided\"");
        String decided = html.substring(html.indexOf("id=\"decided\""));

        assertThat(awaiting).contains("Ана Кандидат").doesNotContain("Христина Кандидат");
        assertThat(decided).contains("Христина Кандидат").doesNotContain("Ана Кандидат");
        // Art. 26(3) (RC.3): the mentor is not among those who may know the шифра.
        assertThat(html).doesNotContain("INF-0001").doesNotContain("INF-0002");
    }

    @Test
    @WithMockUser(username = "mentor", roles = "MENTOR")
    void the_councils_review_replaces_the_notice_that_one_is_due() throws Exception {
        // Elaborate p.18, rule 4 (T6.8).
        given(currentUser.requireUsername()).willReturn("mentor");
        given(subjects.selectionFor(1L, "mentor")).willReturn(selection(null));
        assertThat(subjectsPage()).contains("го разгледува советот на студиската програма").doesNotContain("??");

        CrossProgrammeReview review = new CrossProgrammeReview();
        review.setOutcome("MEASURES");
        review.setNote("Без темата за длабоко учење.");
        review.setReviewedAt(Instant.parse("2026-10-12T10:00:00Z"));
        given(subjects.selectionFor(1L, "mentor")).willReturn(selection(review));

        assertThat(subjectsPage()).contains("Советот на 12.10.2026 го разгледа изборот")
                .contains("Без темата за длабоко учење.")
                .doesNotContain("го разгледува советот на студиската програма").doesNotContain("??");
    }

    private String subjectsPage() throws Exception {
        return mvc.perform(get("/mentor/candidates/1/subjects")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    /** One subject from another programme, so rule 4 applies. */
    private static SubjectEnrolmentService.SubjectSelection selection(CrossProgrammeReview review) {
        var rules = SelectionRules.evaluate(
                List.of(new SelectionRules.ChosenCourse(1L, "INF", java.util.Set.of(4L))),
                new SelectionRules.Structure(java.util.Set.of(), 1, 5));
        return new SubjectEnrolmentService.SubjectSelection(1L, "Ана Кандидат", "INF-0001", "2026/2027",
                "FINAL_ACCEPTED", List.of(), List.of(), rules, false, review);
    }

    @Test
    @WithMockUser(username = "mentor", roles = "MENTOR")
    void the_stage_is_derived_from_the_status_not_picked_from_a_dropdown() throws Exception {
        Application early = application(1L, "INF-0001", "Ана", "UNDER_ACADEMIC_REVIEW");
        Application admitted = application(2L, "INF-0002", "Христина", "FINAL_ACCEPTED");
        given(mentors.candidatesFor("mentor")).willReturn(List.of(early, admitted));
        given(mentors.consentsFor("mentor")).willReturn(List.of(
                consent(admitted, "INITIAL", true, "2026-05-02T10:00:00Z")));

        String html = page();

        assertThat(html).doesNotContain("<select name=\"stage\"");
        assertThat(rowOf(html, "Ана Кандидат")).contains("name=\"stage\" value=\"INITIAL\"");
        assertThat(rowOf(html, "Христина Кандидат")).contains("name=\"stage\" value=\"FINAL\"");
    }

    @Test
    @WithMockUser(username = "mentor", roles = "MENTOR")
    void nothing_is_offered_between_the_two_windows() throws Exception {
        // PRELIMINARY_ACCEPTED: the initial consent has done its work (V3 relied on it) and
        // the final one is not due until the конечна листа.
        Application provisional = application(1L, "INF-0001", "Ана", "PRELIMINARY_ACCEPTED");
        given(mentors.candidatesFor("mentor")).willReturn(List.of(provisional));
        given(mentors.consentsFor("mentor")).willReturn(List.of(
                consent(provisional, "INITIAL", true, "2026-05-02T10:00:00Z")));

        String row = rowOf(page(), "Ана Кандидат");

        assertThat(row).doesNotContain("/consent").doesNotContain("name=\"granted\"");
    }

    @Test
    @WithMockUser(username = "mentor", roles = "MENTOR")
    void each_consent_is_shown_in_its_own_candidates_row() throws Exception {
        Application granted = application(1L, "INF-0001", "Ана", "RANKED");
        Application refused = application(2L, "INF-0002", "Христина", "RANKED");
        given(mentors.candidatesFor("mentor")).willReturn(List.of(granted, refused));
        given(mentors.consentsFor("mentor")).willReturn(List.of(
                consent(refused, "INITIAL", false, "2026-05-03T10:00:00Z"),
                consent(granted, "INITIAL", true, "2026-05-01T10:00:00Z")));

        String html = page();

        assertThat(rowOf(html, "Ана Кандидат")).contains("Ана").contains("01.05.2026").doesNotContain("03.05.2026");
        assertThat(rowOf(html, "Христина Кандидат")).contains("Христина").contains("03.05.2026").doesNotContain("01.05.2026");
    }

    @Test
    @WithMockUser(username = "mentor", roles = "MENTOR")
    void only_the_answer_that_would_change_something_is_offered() throws Exception {
        Application granted = application(1L, "INF-0001", "Ана", "RANKED");
        Application open = application(2L, "INF-0002", "Христина", "RANKED");
        given(mentors.candidatesFor("mentor")).willReturn(List.of(granted, open));
        given(mentors.consentsFor("mentor")).willReturn(List.of(
                consent(granted, "INITIAL", true, "2026-05-01T10:00:00Z")));

        String html = page();

        assertThat(rowOf(html, "Ана Кандидат"))
                .contains("value=\"false\"").doesNotContain("value=\"true\"");
        assertThat(rowOf(html, "Христина Кандидат"))
                .contains("value=\"false\"").contains("value=\"true\"");
    }

    private String page() throws Exception {
        given(currentUser.requireUsername()).willReturn("mentor");
        given(currentUser.isMentor()).willReturn(true);
        return mvc.perform(get("/mentor/candidates"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    /** The table row of the named candidate (the mentor sees no шифра, RC.3). */
    private static String rowOf(String html, String name) {
        int at = html.indexOf(name);
        return html.substring(html.lastIndexOf("<tr", at), html.indexOf("</tr>", at));
    }

    private static String between(String html, String from, String to) {
        return html.substring(html.indexOf(from), html.indexOf(to));
    }

    private Application application(Long id, String code, String firstName, String status) {
        StudyProgram program = new StudyProgram();
        program.setCode("INF");
        program.setName("Информатика");
        program.setNameEn("Informatics");

        Call call = new Call();
        call.setId(1L);
        call.setAcademicYear("2026/2027");
        call.setName("Конкурс");

        CallStudyProgram csp = new CallStudyProgram();
        csp.setId(1L);
        csp.setCall(call);
        csp.setStudyProgram(program);

        Candidate candidate = new Candidate();
        candidate.setId(id);
        candidate.setFirstName(firstName);
        candidate.setLastName("Кандидат");
        candidate.setDateOfBirth(LocalDate.parse("1998-04-12"));

        Application application = new Application();
        application.setId(id);
        application.setApplicationCode(code);
        application.setStatus(status);
        application.setCandidate(candidate);
        application.setCallStudyProgram(csp);
        return application;
    }

    private MentorConsent consent(Application application, String stage, boolean granted, String decidedAt) {
        Mentor mentor = new Mentor();
        mentor.setId(1L);

        MentorConsent consent = new MentorConsent();
        consent.setApplication(application);
        consent.setMentor(mentor);
        consent.setStage(stage);
        consent.setGranted(granted);
        consent.setDecidedAt(Instant.parse(decidedAt));
        return consent;
    }
}
