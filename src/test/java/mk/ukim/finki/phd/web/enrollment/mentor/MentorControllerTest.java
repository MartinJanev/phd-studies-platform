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
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.admission.MentorService;
import mk.ukim.finki.phd.service.enrollment.SubjectEnrolmentService;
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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.matchesRegex;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The mentor's consent screen. Its stage select must remember what was last recorded. */
@WebMvcTest(MentorController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
class MentorControllerTest {

    @Autowired MockMvc mvc;

    @MockBean MentorService mentors;
    @MockBean SubjectEnrolmentService subjects;
    @MockBean CurrentUser currentUser;

    @Test
    @WithMockUser(username = "mentor", roles = "MENTOR")
    void the_stage_select_opens_on_the_stage_last_recorded_for_that_candidate() throws Exception {
        Application first = application(1L, "INF-0001", "Ана");
        Application second = application(2L, "INF-0002", "Христина");

        given(currentUser.requireUsername()).willReturn("mentor");
        given(currentUser.isMentor()).willReturn(true);
        given(mentors.candidatesFor("mentor")).willReturn(List.of(first, second));
        // Application 1 is at FINAL; application 2 has only the INITIAL consent. The two
        // rows must therefore open on different stages — a single global default cannot be
        // right for both, which is the bug.
        given(mentors.consentsFor("mentor")).willReturn(List.of(
                consent(first, "INITIAL", "2026-05-01T10:00:00Z"),
                consent(first, "FINAL", "2026-06-01T10:00:00Z"),
                consent(second, "INITIAL", "2026-05-02T10:00:00Z")));

        String html = mvc.perform(get("/mentor/candidates"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("INF-0001"))))
                .andReturn().getResponse().getContentAsString();

        String rowOne = between(html, "Ана Кандидат", "Христина Кандидат");
        String rowTwo = html.substring(html.indexOf("Христина Кандидат"));

        org.assertj.core.api.Assertions.assertThat(rowOne)
                .as("the candidate whose FINAL consent is recorded opens on FINAL")
                .containsPattern("value=\"FINAL\"[^>]*selected");
        org.assertj.core.api.Assertions.assertThat(rowTwo)
                .as("the candidate with only an INITIAL consent opens on INITIAL")
                .containsPattern("value=\"INITIAL\"[^>]*selected");
    }

    @Test
    @WithMockUser(username = "mentor", roles = "MENTOR")
    void a_candidate_with_no_consent_yet_opens_on_initial() throws Exception {
        given(currentUser.requireUsername()).willReturn("mentor");
        given(currentUser.isMentor()).willReturn(true);
        given(mentors.candidatesFor("mentor")).willReturn(List.of(application(1L, "INF-0001", "Ана")));
        given(mentors.consentsFor("mentor")).willReturn(List.of());

        mvc.perform(get("/mentor/candidates"))
                .andExpect(status().isOk())
                .andExpect(content().string(matchesRegex("(?s).*value=\"INITIAL\"[^>]*selected.*")));
    }

    private static String between(String html, String from, String to) {
        return html.substring(html.indexOf(from), html.indexOf(to));
    }

    private Application application(Long id, String code, String firstName) {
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
        application.setStatus("PRELIMINARY_ACCEPTED");
        application.setCandidate(candidate);
        application.setCallStudyProgram(csp);
        return application;
    }

    private MentorConsent consent(Application application, String stage, String decidedAt) {
        Mentor mentor = new Mentor();
        mentor.setId(1L);

        MentorConsent consent = new MentorConsent();
        consent.setApplication(application);
        consent.setMentor(mentor);
        consent.setStage(stage);
        consent.setGranted(true);
        consent.setDecidedAt(Instant.parse(decidedAt));
        return consent;
    }
}
