package mk.ukim.finki.phd.web.activities;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.activities.ActivityDefinition;
import mk.ukim.finki.phd.model.activities.ActivityEvent;
import mk.ukim.finki.phd.model.activities.ActivitySubmission;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionService;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionService.Obligation;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionService.StudentActivities;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionService.SubmissionView;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.web.activities.student.MyActivitiesController;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A42.2d: the doctoral student's own Art. 42 screen. */
@WebMvcTest(MyActivitiesController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
@WithMockUser(username = "student", roles = "CANDIDATE")
class MyActivitiesControllerTest {

    @Autowired MockMvc mvc;

    @MockBean ActivitySubmissionService service;
    @MockBean CurrentUser currentUser;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("student");
        given(currentUser.role()).willReturn(Optional.of(ActorRole.CANDIDATE));
    }

    private static ActivityDefinition konf1() {
        StudyProgram p = new StudyProgram();
        p.setCode("KNI");
        ActivityDefinition d = new ActivityDefinition();
        d.setId(1L);
        d.setStudyProgram(p);
        d.setKind("CONFERENCE");
        d.setCode("КОНФ-1");
        d.setSemester((short) 2);
        d.setEcts(new BigDecimal("4"));
        return d;
    }

    private static ActivityEvent open(ActivityDefinition d) {
        ActivityEvent e = new ActivityEvent();
        e.setId(9L);
        e.setDefinition(d);
        e.setAcademicYear("2098/2099");
        e.setStatus("OPEN");
        e.setSubmissionDeadline(Instant.parse("2098-03-01T22:59:00Z"));
        return e;
    }

    @Test
    void the_overview_lists_obligations_ects_and_offers_to_apply() throws Exception {
        ActivityDefinition d = konf1();
        given(service.forStudent("student")).willReturn(Optional.of(new StudentActivities(
                null, List.of(new Obligation(d, null, List.of(open(d)), List.of())), BigDecimal.ZERO)));

        mvc.perform(get("/my/activities")).andExpect(status().isOk())
                .andExpect(content().string(containsString("КОНФ-1")))
                .andExpect(content().string(containsString("0 од 18")))
                .andExpect(content().string(containsString("/my/activities/events/9/start")))
                .andExpect(content().string(not(containsString("??"))));
    }

    @Test
    void someone_without_a_dossier_is_told_so() throws Exception {
        given(service.forStudent("student")).willReturn(Optional.empty());
        mvc.perform(get("/my/activities")).andExpect(status().isOk())
                .andExpect(content().string(containsString("запишан студент")));
    }

    @Test
    void a_returned_application_shows_its_reason_and_offers_resubmission() throws Exception {
        ActivityDefinition d = konf1();
        ActivitySubmission s = new ActivitySubmission();
        s.setId(5L);
        s.setEvent(open(d));
        s.setTitle("Преглед");
        s.setStatus("RETURNED");
        SubmissionView view = new SubmissionView(s, List.of(), List.of(), List.of("SUBMITTED", "WITHDRAWN"),
                List.of("O11_GK", "CONFERENCE_PAPER", "PRESENTATION"), List.of());
        given(service.view(eq(5L), any())).willReturn(view);

        mvc.perform(get("/my/activities/5")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Вратена за корекција")))
                .andExpect(content().string(containsString("Поднеси повторно")))
                .andExpect(content().string(containsString("Образец О11-ГК")))
                .andExpect(content().string(containsString("/my/activities/5/upload")))
                .andExpect(content().string(not(containsString("??"))));
    }

    @Test
    void applying_starts_a_draft_and_opens_it() throws Exception {
        given(service.startDraft(9L, "Преглед", "student")).willReturn(5L);
        mvc.perform(post("/my/activities/events/9/start").with(csrf()).param("title", "Преглед"))
                .andExpect(redirectedUrl("/my/activities/5"))
                .andExpect(flash().attribute("noticeKey", "activities.my.notice.started"));
    }

    @Test
    void an_upload_goes_to_the_service_as_the_student() throws Exception {
        mvc.perform(multipart("/my/activities/5/upload")
                        .file(new MockMultipartFile("file", "o11.pdf", "application/pdf", new byte[]{1}))
                        .param("documentType", "O11_GK").with(csrf()))
                .andExpect(redirectedUrl("/my/activities/5"))
                .andExpect(flash().attribute("noticeKey", "activities.my.notice.uploaded"));
        then(service).should().upload(eq(5L), eq("O11_GK"), any(), eq(ActorRole.CANDIDATE), eq("student"));
    }

    @Test
    void a_refused_submission_says_what_to_check() throws Exception {
        willThrow(new TransitionNotAllowedException("guard", new RuntimeException("x")))
                .given(service).submit(any(), any());
        mvc.perform(post("/my/activities/5/submit").with(csrf()))
                .andExpect(flash().attribute("errorKey", "activities.my.error.submit"));
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void staff_are_kept_out() throws Exception {
        mvc.perform(get("/my/activities")).andExpect(status().isForbidden());
    }

    @Test
    void a_post_without_csrf_is_refused() throws Exception {
        mvc.perform(post("/my/activities/5/submit")).andExpect(status().isForbidden());
    }
}
