package mk.ukim.finki.phd.web.enrollment;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.model.enrollment.Course;
import mk.ukim.finki.phd.model.enrollment.SubjectChangeRequest;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.enrollment.SubjectChangeRequestService;
import mk.ukim.finki.phd.service.enrollment.SubjectChangeRequestService.ChangeForm;
import mk.ukim.finki.phd.service.enrollment.SubjectEnrolmentService;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import mk.ukim.finki.phd.web.enrollment.candidate.MySubjectChangeController;
import mk.ukim.finki.phd.web.enrollment.council.SubjectChangeCouncilController;
import mk.ukim.finki.phd.web.enrollment.mentor.SubjectChangeMentorController;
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
import java.util.Map;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** RC.13b: the молба for changing subjects, filed by the student or mentor and decided by the совет. */
@WebMvcTest({SubjectChangeMentorController.class, MySubjectChangeController.class, SubjectChangeCouncilController.class})
@Import({SecurityConfig.class, ErrorKeys.class})
class SubjectChangeControllersTest {

    @Autowired MockMvc mvc;

    @MockBean SubjectChangeRequestService service;
    @MockBean SubjectEnrolmentService subjects;
    @MockBean CurrentUser currentUser;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("user");
    }

    private static Application application() {
        StudyProgram p = new StudyProgram();
        p.setCode("KNI");
        p.setName("КНИ");
        CallStudyProgram csp = new CallStudyProgram();
        csp.setStudyProgram(p);
        Candidate c = new Candidate();
        c.setFirstName("Марко");
        c.setLastName("Николов");
        Application a = new Application();
        a.setId(1L);
        a.setCandidate(c);
        a.setCallStudyProgram(csp);
        a.setApplicationCode("КНИ-2026-002");
        return a;
    }

    private static SubjectChangeRequest request(String decision) {
        Course course = new Course();
        course.setName("Визуелизација");
        SubjectChangeRequest r = new SubjectChangeRequest();
        r.setId(4L);
        r.setApplication(application());
        r.setRequestedByRole("MENTOR");
        r.setRequestedBy("mentor");
        r.setRationale("Не е поврзан со темата.");
        r.setDecision(decision);
        if (decision != null) {
            r.setDecisionRationale("Одобрено.");
            r.setDecidedBy("sovet");
            r.setDecidedAt(Instant.parse("2098-02-01T10:00:00Z"));
        }
        r.addItem(course, "DROP");
        return r;
    }

    @Test
    @WithMockUser(username = "mentor", roles = "MENTOR")
    void the_mentor_sees_the_form_and_files() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.MENTOR));
        given(service.form(eq(1L), any())).willReturn(new ChangeForm(application(), List.of(), List.of(),
                List.of(request(null)), Map.of()));

        mvc.perform(get("/mentor/candidates/1/subject-changes")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Марко Николов")))
                .andExpect(content().string(containsString("Чека одлука")))
                .andExpect(content().string(not(containsString("??"))));

        mvc.perform(post("/mentor/candidates/1/subject-changes").with(csrf())
                        .param("rationale", "Промена").param("drop", "7").param("add", "9"))
                .andExpect(redirectedUrl("/mentor/candidates/1/subject-changes"))
                .andExpect(flash().attribute("noticeKey", "subjectChange.notice.filed"));
        then(service).should().file(1L, "Промена", null, List.of(7L), List.of(9L), ActorRole.MENTOR, "user");
    }

    @Test
    @WithMockUser(username = "mentor", roles = "MENTOR")
    void the_mentor_applies_the_approved_request() throws Exception {
        SubjectChangeRequest approved = request("APPROVED");
        Course replacement = new Course();
        replacement.setId(9L);
        replacement.setName("Замена");
        replacement.setSemesterMin((short) 1);
        replacement.setSemesterMax((short) 2);
        approved.addItem(replacement, "ADD");
        given(service.form(eq(1L), any())).willReturn(new ChangeForm(application(), List.of(), List.of(),
                List.of(approved), Map.of()));

        mvc.perform(get("/mentor/candidates/1/subject-changes")).andExpect(status().isOk())
                .andExpect(content().string(containsString("/mentor/candidates/1/subject-changes/4/apply")))
                .andExpect(content().string(containsString("name=\"semester\"")));
        mvc.perform(post("/mentor/candidates/1/subject-changes/4/apply").with(csrf()).param("semester", "2"))
                .andExpect(redirectedUrl("/mentor/candidates/1/subject-changes"))
                .andExpect(flash().attribute("noticeKey", "subjectChange.notice.applied"));
        then(subjects).should().applyApprovedChange(1L, 4L, List.of((short) 2), "user");
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void a_candidate_who_is_not_enrolled_is_told_so() throws Exception {
        given(service.enrolledApplicationOf(any())).willReturn(Optional.empty());
        mvc.perform(get("/my/subject-changes")).andExpect(status().isOk())
                .andExpect(content().string(containsString("запишан студент")))
                .andExpect(content().string(not(containsString("??"))));
    }

    @Test
    @WithMockUser(username = "student", roles = "CANDIDATE")
    void the_student_files_their_own() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.CANDIDATE));
        given(service.enrolledApplicationOf(any())).willReturn(Optional.of(1L));
        willThrow(new IllegalArgumentException("subjectChange.error.noSubjects"))
                .given(service).file(any(), any(), any(), any(), any(), any(), any());
        mvc.perform(post("/my/subject-changes").with(csrf()).param("rationale", "Промена"))
                .andExpect(flash().attribute("errorKey", "subjectChange.error.noSubjects"));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void the_council_sees_the_inbox_and_decides() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.SP_COUNCIL));
        given(service.awaitingDecision()).willReturn(List.of(request(null)));
        given(service.decided()).willReturn(List.of(request("APPROVED")));
        given(service.forDecision(4L)).willReturn(request(null));

        mvc.perform(get("/council/subject-changes")).andExpect(status().isOk())
                .andExpect(content().string(containsString("/council/subject-changes/4")))
                .andExpect(content().string(containsString("Одобрена")))
                .andExpect(content().string(not(containsString("??"))));
        mvc.perform(get("/council/subject-changes/4")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Се откажува")))
                .andExpect(content().string(containsString("/council/subject-changes/4/decide")))
                .andExpect(content().string(not(containsString("??"))));

        mvc.perform(post("/council/subject-changes/4/decide").with(csrf()).param("approve", "true").param("rationale", "Да"))
                .andExpect(flash().attribute("noticeKey", "subjectChange.notice.approved"));
        then(service).should().decide(4L, true, "Да", ActorRole.SP_COUNCIL, "user");
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void the_coordinator_does_not_decide() throws Exception {
        mvc.perform(get("/council/subject-changes")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void a_post_without_csrf_is_refused() throws Exception {
        mvc.perform(post("/council/subject-changes/4/decide").param("approve", "true")).andExpect(status().isForbidden());
    }
}
