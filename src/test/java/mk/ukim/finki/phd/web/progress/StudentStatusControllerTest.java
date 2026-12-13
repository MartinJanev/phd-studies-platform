package mk.ukim.finki.phd.web.progress;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.enrollment.StudentHold;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.HoldGround;
import mk.ukim.finki.phd.model.enumerations.StudentAttention;
import mk.ukim.finki.phd.model.enumerations.StudentEndReason;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.progress.StudentStatusService;
import mk.ukim.finki.phd.service.progress.StudentStatusService.Detail;
import mk.ukim.finki.phd.service.progress.StudentStatusService.Overview;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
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

/** The staff screens for a doctoral student's status (RC.15), through the real templates and bundle. */
@WebMvcTest(StudentStatusController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
@WithMockUser(username = "sovet", roles = "SP_COUNCIL")
class StudentStatusControllerTest {

    @Autowired MockMvc mvc;

    @MockBean StudentStatusService statuses;
    @MockBean CurrentUser currentUser;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("sovet");
        given(currentUser.role()).willReturn(Optional.of(ActorRole.SP_COUNCIL));
    }

    private static DoctoralStudent student(String academicStatus, String endedReason) {
        StudyProgram programme = new StudyProgram();
        programme.setCode("INF");
        programme.setName("Информатика");
        CallStudyProgram csp = new CallStudyProgram();
        csp.setStudyProgram(programme);
        Candidate candidate = new Candidate();
        candidate.setFirstName("Ана");
        candidate.setLastName("Стојанова");
        Application application = new Application();
        application.setCandidate(candidate);
        application.setCallStudyProgram(csp);
        DoctoralStudent s = new DoctoralStudent();
        s.setId(7L);
        s.setApplication(application);
        s.setMatriculationNumber("M-2024-001");
        s.setAcademicStatus(academicStatus);
        s.setEndedReason(endedReason);
        return s;
    }

    private void givenDetail(String academicStatus, String endedReason, boolean stopped, boolean passed,
                             List<StudentHold> holds) {
        Overview o = new Overview(student(academicStatus, endedReason), LocalDate.of(2030, 10, 1), stopped, passed, 6,
                List.of(StudentAttention.values()));
        given(statuses.detail(org.mockito.ArgumentMatchers.eq(7L), any(), any())).willReturn(new Detail(o, holds, List.of(), List.of()));
    }

    private String detailHtml() throws Exception {
        return mvc.perform(get("/students/7")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    /** TX.22: the service scopes by person, so every call — reads included — names the actor. */
    @Test
    void semester_uses_the_logged_in_actor() throws Exception {
        mvc.perform(post("/students/7/semester").with(csrf()).param("semester", "3").param("note", "Registration"))
                .andExpect(redirectedUrl("/students/7"))
                .andExpect(flash().attribute("noticeKey", "students.semester.saved"));
        then(statuses).should().recordSemester(7L, (short) 3, "Registration", ActorRole.SP_COUNCIL, "sovet");
    }

    @Test
    void a_student_of_another_programme_is_forbidden_not_shown() throws Exception {
        given(statuses.detail(org.mockito.ArgumentMatchers.eq(7L), any(), any()))
                .willThrow(new org.springframework.security.access.AccessDeniedException("other programme"));

        mvc.perform(get("/students/7")).andExpect(status().isForbidden());

        mvc.perform(get("/students")).andExpect(status().isOk());
        then(statuses).should().students(ActorRole.SP_COUNCIL, "sovet");
    }

    @Test
    void lists_every_student_with_status_and_deadline() throws Exception {
        given(statuses.students(any(), any())).willReturn(List.of(
                new Overview(student("ON_HOLD", null), LocalDate.of(2030, 10, 1), true, false, 0,
                        List.of(StudentAttention.HOLD_NOT_REACTIVATED))));

        mvc.perform(get("/students")).andExpect(status().isOk())
                .andExpect(content().string(containsString("M-2024-001")))
                .andExpect(content().string(containsString("Ана Стојанова")))
                .andExpect(content().string(containsString("Мирување")))
                .andExpect(content().string(containsString("01.10.2030")))
                .andExpect(content().string(containsString("рокот не тече")))
                .andExpect(content().string(containsString("Потребна е проверка")))
                .andExpect(content().string(containsString("Студирањето не е активирано по мирувањето")))
                .andExpect(content().string(containsString("/students/7")));
    }

    /** RC.15: every condition is named on the file, with its article. */
    @Test
    void the_file_says_what_needs_a_check_and_under_which_article() throws Exception {
        givenDetail("ENROLLED_DOCTORAL", null, false, false, List.of());

        assertThat(detailHtml()).contains("Потребна е проверка", "чл. 76(2)", "чл. 76(3)", "чл. 78(4)", "чл. 79(1)")
                .doesNotContain("??studentAttention");
    }

    @Test
    void a_studying_student_can_be_put_on_hold_interrupted_extended_or_ended_but_not_resumed() throws Exception {
        givenDetail("ENROLLED_DOCTORAL", null, false, false, List.of());

        String html = detailHtml();

        assertThat(html).contains("/students/7/hold", "/students/7/interrupt", "/students/7/extend", "/students/7/end")
                .doesNotContain("/students/7/resume");
        // every ground of Art. 77(2) and every reason is offered, in words
        assertThat(html).contains("Бременост", "Семејни причини", "Друг случај за чија оправданост одлучува советот",
                "истечен рок за завршување на студиите", "според Законот за високото образование");
        // 6 of the 24 months are used
        assertThat(html).containsPattern("name=\"months\"[^>]*max=\"18\"");
    }

    @Test
    void a_student_on_hold_can_be_resumed_with_a_date_and_shows_the_stopped_clock() throws Exception {
        StudentHold hold = new StudentHold();
        hold.setGround("ILLNESS");
        hold.setDecisionRef("02-55/3");
        hold.setStartedOn(LocalDate.of(2026, 3, 1));
        givenDetail("ON_HOLD", null, true, false, List.of(hold));

        String html = detailHtml();

        assertThat(html).contains("/students/7/resume", "name=\"on\"", "рокот не тече",
                        "01.03.2026", "02-55/3", "сè уште мирува", "Болест подолга од еден семестар")
                .doesNotContain("/students/7/hold", "/students/7/interrupt");
    }

    @Test
    void an_interrupted_student_resumes_without_a_date() throws Exception {
        givenDetail("INTERRUPTED", null, false, false, List.of());

        assertThat(detailHtml()).contains("/students/7/resume", "Чл. 79(3)").doesNotContain("name=\"on\"");
    }

    @Test
    void an_ended_status_offers_nothing_and_says_why_it_ended() throws Exception {
        givenDetail("ENDED", "DEADLINE_EXPIRED", false, true, List.of());

        assertThat(detailHtml()).contains("Престанок на статусот", "истечен рок", "повторно да конкурира")
                .doesNotContain("/students/7/hold", "/students/7/resume", "/students/7/extend", "/students/7/end");
    }

    @Test
    void each_action_is_recorded_as_the_logged_in_account_in_its_role() throws Exception {
        mvc.perform(post("/students/7/hold").with(csrf()).param("ground", "ILLNESS")
                        .param("decisionRef", "02-55/3").param("startedOn", "2026-03-01")
                        .param("expectedEndOn", "2026-08-31"))
                .andExpect(redirectedUrl("/students/7"))
                .andExpect(flash().attribute("noticeKey", "students.notice.onHold"));
        then(statuses).should().putOnHold(7L, HoldGround.ILLNESS, "02-55/3", LocalDate.of(2026, 3, 1),
                LocalDate.of(2026, 8, 31), ActorRole.SP_COUNCIL, "sovet");

        mvc.perform(post("/students/7/resume").with(csrf()).param("on", "2026-09-01"))
                .andExpect(flash().attribute("noticeKey", "students.notice.resumed"));
        then(statuses).should().resume(7L, LocalDate.of(2026, 9, 1), null, ActorRole.SP_COUNCIL, "sovet");

        mvc.perform(post("/students/7/interrupt").with(csrf()).param("note", "no semester"))
                .andExpect(flash().attribute("noticeKey", "students.notice.interrupted"));
        then(statuses).should().interrupt(7L, "no semester", ActorRole.SP_COUNCIL, "sovet");

        mvc.perform(post("/students/7/end").with(csrf()).param("reason", "BY_LAW").param("note", "withdrew"))
                .andExpect(flash().attribute("noticeKey", "students.notice.ended"));
        then(statuses).should().end(7L, StudentEndReason.BY_LAW, "withdrew", ActorRole.SP_COUNCIL, "sovet");

        mvc.perform(post("/students/7/extend").with(csrf()).param("months", "12").param("decisionRef", "02-9"))
                .andExpect(flash().attribute("noticeKey", "students.notice.extended"));
        then(statuses).should().extendDeadline(7L, 12, "02-9", ActorRole.SP_COUNCIL, "sovet");
    }

    @Test
    void a_refusal_is_shown_as_its_message_and_never_as_the_databases_text() throws Exception {
        givenDetail("ENROLLED_DOCTORAL", null, false, false, List.of());
        for (String key : List.of("students.error.wrongStatus", "students.error.holdIncomplete",
                "students.error.decisionRequired", "students.error.futureDate", "students.error.resumeDate",
                "students.error.reasonRequired", "students.error.ended", "students.error.deadlineNotPassed",
                "students.error.notOnHold", "students.error.noteRequired", "students.error.deadlinePassed",
                "students.error.extensionLimit", "students.error.expectedEnd")) {
            willThrow(new IllegalStateException(key)).given(statuses).extendDeadline(any(), anyInt(), any(), any(), any());
            mvc.perform(post("/students/7/extend").with(csrf()).param("months", "1").param("decisionRef", "x"))
                    .andExpect(flash().attribute("errorKey", key));
            // and the key resolves to text on the page
            String html = mvc.perform(get("/students/7").flashAttr("errorKey", key)).andReturn()
                    .getResponse().getContentAsString();
            assertThat(html).as(key).doesNotContain("??" + key);
        }
        willThrow(new RuntimeException("ERROR: Art. 76(3): the рок may be extended"))
                .given(statuses).extendDeadline(any(), anyInt(), any(), any(), any());
        mvc.perform(post("/students/7/extend").with(csrf()).param("months", "1").param("decisionRef", "x"))
                .andExpect(flash().attribute("errorKey", "students.error.failed"));
        for (String key : List.of("students.notice.onHold", "students.notice.resumed", "students.notice.interrupted",
                "students.notice.ended", "students.notice.extended", "students.error.failed")) {
            String attr = key.contains("notice") ? "noticeKey" : "errorKey";
            assertThat(mvc.perform(get("/students/7").flashAttr(attr, key)).andReturn()
                    .getResponse().getContentAsString()).as(key).doesNotContain("??" + key);
        }
    }

    @Test
    void a_reason_or_ground_that_does_not_exist_is_a_bad_request() throws Exception {
        mvc.perform(post("/students/7/end").with(csrf()).param("reason", "BORED")).andExpect(status().isBadRequest());
        mvc.perform(post("/students/7/hold").with(csrf()).param("ground", "BORED").param("decisionRef", "x")
                .param("startedOn", "2026-03-01")).andExpect(status().isBadRequest());
        then(statuses).shouldHaveNoInteractions();
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void a_candidate_cannot_reach_the_staff_screens() throws Exception {
        mvc.perform(get("/students")).andExpect(status().isForbidden());
        mvc.perform(post("/students/7/semester").with(csrf()).param("semester", "3").param("note", "x"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/students/7/end").with(csrf()).param("reason", "BY_LAW")).andExpect(status().isForbidden());
        then(statuses).shouldHaveNoInteractions();
    }

    @Test
    void a_post_without_the_csrf_token_is_refused() throws Exception {
        mvc.perform(post("/students/7/interrupt")).andExpect(status().isForbidden());
        then(statuses).shouldHaveNoInteractions();
    }
}
