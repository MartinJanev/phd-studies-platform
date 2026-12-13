package mk.ukim.finki.phd.web.activities;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.activities.ActivityDefinition;
import mk.ukim.finki.phd.model.activities.ActivityEvent;
import mk.ukim.finki.phd.model.activities.ActivitySubmission;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionService;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionService.Intake;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionService.O12;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionService.RegisteredStudent;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionService.Row;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.web.activities.coordinator.ActivityIntakeController;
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

/** A42.2e: the organiser's intake of an event's пријави (diagram A.1). */
@WebMvcTest(ActivityIntakeController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
@WithMockUser(username = "koordinator", roles = "COORDINATOR")
class ActivityIntakeControllerTest {

    @Autowired MockMvc mvc;

    @MockBean ActivitySubmissionService service;
    @MockBean CurrentUser currentUser;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("koordinator");
        given(currentUser.role()).willReturn(Optional.of(ActorRole.COORDINATOR));
    }

    private static Intake intake(String status, List<String> next) {
        StudyProgram programme = new StudyProgram();
        programme.setCode("KNI");
        ActivityDefinition d = new ActivityDefinition();
        d.setStudyProgram(programme);
        d.setKind("CONFERENCE");
        d.setCode("КОНФ-1");
        ActivityEvent e = new ActivityEvent();
        e.setId(9L);
        e.setDefinition(d);
        e.setAcademicYear("2098/2099");
        e.setStatus("OPEN");
        Candidate c = new Candidate();
        c.setFirstName("Марко");
        c.setLastName("Николов");
        Application a = new Application();
        a.setCandidate(c);
        DoctoralStudent st = new DoctoralStudent();
        st.setApplication(a);
        ActivitySubmission s = new ActivitySubmission();
        s.setId(5L);
        s.setStudent(st);
        s.setEvent(e);
        s.setTitle("Преглед на литературата");
        s.setStatus(status);
        return new Intake(e, List.of(new Row(s, List.of(), next)));
    }

    @Test
    void the_inbox_offers_return_and_accept_for_a_submitted_one() throws Exception {
        given(service.intake(eq(9L), any(), any())).willReturn(intake("SUBMITTED", List.of("RETURNED", "ACCEPTED")));

        mvc.perform(get("/activities/events/9/intake")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Марко Николов")))
                .andExpect(content().string(containsString("Поднесена")))
                .andExpect(content().string(containsString("/activities/events/9/submissions/5/accept")))
                .andExpect(content().string(containsString("/activities/events/9/submissions/5/return")))
                .andExpect(content().string(not(containsString("??"))));
        then(service).should().intake(9L, ActorRole.COORDINATOR, "koordinator");
    }

    @Test
    void an_accepted_one_offers_neither() throws Exception {
        given(service.intake(eq(9L), any(), any())).willReturn(intake("ACCEPTED", List.of()));
        mvc.perform(get("/activities/events/9/intake")).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/submissions/5/accept"))))
                .andExpect(content().string(not(containsString("??"))));
    }

    @Test
    void returning_passes_the_reason_and_the_actor() throws Exception {
        mvc.perform(post("/activities/events/9/submissions/5/return").with(csrf()).param("reason", "Нема потпис."))
                .andExpect(redirectedUrl("/activities/events/9/intake"))
                .andExpect(flash().attribute("noticeKey", "activities.notice.returned"));
        then(service).should().returnToStudent(5L, "Нема потпис.", ActorRole.COORDINATOR, "koordinator");
    }

    @Test
    void a_return_without_a_reason_says_so() throws Exception {
        willThrow(new IllegalArgumentException("activities.error.reasonRequired"))
                .given(service).returnToStudent(any(), any(), any(), any());
        mvc.perform(post("/activities/events/9/submissions/5/return").with(csrf()).param("reason", " "))
                .andExpect(flash().attribute("errorKey", "activities.error.reasonRequired"));
    }

    @Test
    void accepting_and_moving() throws Exception {
        mvc.perform(post("/activities/events/9/submissions/5/accept").with(csrf()))
                .andExpect(flash().attribute("noticeKey", "activities.notice.accepted"));
        mvc.perform(post("/activities/events/9/submissions/5/move").with(csrf()).param("up", "true"))
                .andExpect(flash().attribute("noticeKey", "activities.notice.moved"));
        then(service).should().moveOnAgenda(5L, true, ActorRole.COORDINATOR, "koordinator");
    }

    // ---- A42.2f: О12 ----------------------------------------------------------------

    private void o12(List<RegisteredStudent> students, long unchecked) {
        ActivityEvent event = intake("ACCEPTED", List.of()).event();
        event.getDefinition().getStudyProgram().setName("Компјутерски науки и инженерство");
        given(service.o12(eq(9L), any(), any())).willReturn(new O12(event, students, unchecked));
    }

    @Test
    void the_o12_names_the_form_the_programme_and_each_student() throws Exception {
        o12(List.of(new RegisteredStudent("Марко Николов", "M-1", "д-р Биљана Тојтовска", "Преглед на литературата"),
                new RegisteredStudent("Бојан Петров", "M-2", null, "Втор труд")), 0);

        mvc.perform(get("/activities/events/9/o12")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Образец О12")))
                .andExpect(content().string(containsString("Список на студенти пријавени за годишна конференција")))
                .andExpect(content().string(containsString("Компјутерски науки и инженерство")))
                .andExpect(content().string(containsString("КОНФ-1 · 2098/2099")))
                .andExpect(content().string(containsString("Марко Николов")))
                .andExpect(content().string(containsString("M-1")))
                .andExpect(content().string(containsString("д-р Биљана Тојтовска")))
                .andExpect(content().string(containsString("<td>—</td>")))
                .andExpect(content().string(not(containsString("Непроверени"))))
                .andExpect(content().string(not(containsString("??"))));
        then(service).should().o12(9L, ActorRole.COORDINATOR, "koordinator");
    }

    @Test
    void the_o12_warns_of_unchecked_applications_outside_the_printed_page() throws Exception {
        o12(List.of(), 2);
        mvc.perform(get("/activities/events/9/o12").param("lang", "en")).andExpect(status().isOk())
                .andExpect(content().string(containsString("class=\"error no-print\"")))
                .andExpect(content().string(containsString("Unchecked applications: 2.")))
                .andExpect(content().string(containsString("No accepted applications.")))
                .andExpect(content().string(not(containsString("??"))));
    }

    @Test
    void an_o12_that_is_not_due_yet_is_refused() throws Exception {
        given(service.o12(any(), any(), any())).willThrow(new IllegalStateException("open"));
        mvc.perform(get("/activities/events/9/o12")).andExpect(status().isConflict());
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void a_candidate_is_kept_out() throws Exception {
        mvc.perform(get("/activities/events/9/o12")).andExpect(status().isForbidden());
        mvc.perform(get("/activities/events/9/intake")).andExpect(status().isForbidden());
    }

    @Test
    void a_post_without_csrf_is_refused() throws Exception {
        mvc.perform(post("/activities/events/9/submissions/5/accept")).andExpect(status().isForbidden());
    }
}
