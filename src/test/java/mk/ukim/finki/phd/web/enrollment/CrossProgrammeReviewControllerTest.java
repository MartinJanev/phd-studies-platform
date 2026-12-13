package mk.ukim.finki.phd.web.enrollment;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.model.enrollment.Course;
import mk.ukim.finki.phd.model.enrollment.CrossProgrammeReview;
import mk.ukim.finki.phd.model.enrollment.CrossProgrammeReview.Outcome;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.enrollment.CrossProgrammeReviewRepository.OpenCase;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.enrollment.CrossProgrammeReviewService;
import mk.ukim.finki.phd.service.enrollment.CrossProgrammeReviewService.Detail;
import mk.ukim.finki.phd.service.enrollment.CrossProgrammeReviewService.Elective;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import mk.ukim.finki.phd.web.enrollment.council.CrossProgrammeReviewController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.projection.SpelAwareProxyProjectionFactory;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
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

/** T6.8, elaborate p.18 rule 4: the совет reviews selections with subjects from another programme. */
@WebMvcTest(CrossProgrammeReviewController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
class CrossProgrammeReviewControllerTest {

    @Autowired MockMvc mvc;

    @MockBean CrossProgrammeReviewService service;
    @MockBean CurrentUser currentUser;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("sovet");
        given(currentUser.role()).willReturn(Optional.of(ActorRole.SP_COUNCIL));
    }

    private static Application application() {
        StudyProgram p = new StudyProgram();
        p.setCode("KNI");
        p.setName("Компјутерски науки");
        CallStudyProgram csp = new CallStudyProgram();
        csp.setStudyProgram(p);
        Candidate c = new Candidate();
        c.setFirstName("Марко");
        c.setLastName("Николов");
        Application a = new Application();
        a.setId(7L);
        a.setCandidate(c);
        a.setCallStudyProgram(csp);
        a.setApplicationCode("КНИ-2026-002");
        return a;
    }

    private static CrossProgrammeReview review() {
        Course course = new Course();
        course.setCode("ИНФ-С1");
        course.setName("Разгледан предмет");
        CrossProgrammeReview r = new CrossProgrammeReview();
        r.setId(3L);
        r.setApplication(application());
        r.setOutcome("MEASURES");
        r.setNote("Без темата за длабоко учење.");
        r.setReviewedBy("sovet");
        r.setReviewedAt(Instant.parse("2026-10-12T10:00:00Z"));
        r.getCourses().add(course);
        return r;
    }

    private static Detail detail(boolean open) {
        return new Detail(application(), open, List.of(
                new Elective(31L, "ИНФ-С1 — Машинско учење", "Информатика", (short) 1, new BigDecimal("6.00"),
                        List.of("д-р Прв Наставник"), true, true),
                new Elective(21L, "КНИ-С1 — Визуелизација", null, (short) 2, new BigDecimal("6.00"),
                        List.of(), false, false)),
                open ? List.of() : List.of(review()));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void the_council_sees_what_waits_and_what_it_has_reviewed() throws Exception {
        OpenCase open = new SpelAwareProxyProjectionFactory().createProjection(OpenCase.class, Map.of(
                "applicationId", 9L, "applicationCode", "КНИ-2026-009", "firstName", "Ана", "lastName", "Стојанова",
                "studyProgramId", 1L, "programmeCode", "KNI", "fromOtherProgramme", 2L, "anySigned", true));
        given(service.awaiting(ActorRole.SP_COUNCIL, "sovet")).willReturn(List.of(open));
        given(service.reviewed(ActorRole.SP_COUNCIL, "sovet")).willReturn(List.of(review()));

        mvc.perform(get("/council/cross-programme")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Ана Стојанова")))
                .andExpect(content().string(containsString("href=\"/council/cross-programme/9\"")))
                .andExpect(content().string(containsString("Преземени мерки")))
                .andExpect(content().string(containsString("href=\"/council/cross-programme/7\"")))
                .andExpect(content().string(not(containsString("??"))));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void an_open_case_shows_the_electives_and_the_form() throws Exception {
        given(service.detail(7L, ActorRole.SP_COUNCIL, "sovet")).willReturn(detail(true));

        mvc.perform(get("/council/cross-programme/7")).andExpect(status().isOk())
                .andExpect(content().string(containsString("ИНФ-С1 — Машинско учење")))
                .andExpect(content().string(containsString("д-р Прв Наставник")))
                .andExpect(content().string(containsString("name=\"courseId\" value=\"31\"")))
                .andExpect(content().string(containsString("name=\"courseId\" value=\"21\"")))
                .andExpect(content().string(containsString("value=\"MEASURES\"")))
                .andExpect(content().string(not(containsString("??"))));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void a_reviewed_case_shows_the_finding_and_no_form() throws Exception {
        given(service.detail(7L, ActorRole.SP_COUNCIL, "sovet")).willReturn(detail(false));

        mvc.perform(get("/council/cross-programme/7")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Без темата за длабоко учење.")))
                .andExpect(content().string(containsString("ИНФ-С1 — Разгледан предмет")))
                .andExpect(content().string(not(containsString("name=\"outcome\""))))
                .andExpect(content().string(not(containsString("??"))));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void the_finding_is_recorded_with_the_subjects_that_were_on_the_screen() throws Exception {
        mvc.perform(post("/council/cross-programme/7").with(csrf()).param("outcome", "MEASURES")
                        .param("note", "Без темата.").param("courseId", "31", "21"))
                .andExpect(redirectedUrl("/council/cross-programme/7"))
                .andExpect(flash().attribute("noticeKey", "crossReview.notice.recorded"));

        then(service).should().record(7L, Outcome.MEASURES, "Без темата.", List.of(31L, 21L),
                ActorRole.SP_COUNCIL, "sovet");
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void a_refusal_says_why_and_keeps_what_was_typed() throws Exception {
        willThrow(new IllegalStateException("crossReview.error.changed"))
                .given(service).record(any(), any(), any(), any(), any(), any());

        mvc.perform(post("/council/cross-programme/7").with(csrf()).param("outcome", "MEASURES").param("note", "Мерка"))
                .andExpect(flash().attribute("errorKey", "crossReview.error.changed"))
                .andExpect(flash().attribute("note", "Мерка"));
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void the_coordinator_has_no_part_in_it() throws Exception {
        mvc.perform(get("/council/cross-programme")).andExpect(status().isForbidden());
        mvc.perform(post("/council/cross-programme/7").with(csrf()).param("outcome", "NO_OVERLAP"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void a_post_without_csrf_is_refused() throws Exception {
        mvc.perform(post("/council/cross-programme/7").param("outcome", "NO_OVERLAP")).andExpect(status().isForbidden());
    }
}
