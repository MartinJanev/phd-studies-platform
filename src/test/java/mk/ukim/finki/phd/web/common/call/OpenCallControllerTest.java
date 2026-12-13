package mk.ukim.finki.phd.web.common.call;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.service.common.CallService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * The конкурс as the public sees it (Art. 20(1)). No {@code @WithMockUser} on the class: the
 * point of this screen is that it renders for someone who is not logged in.
 */
@WebMvcTest(OpenCallController.class)
@Import({SecurityConfig.class, mk.ukim.finki.phd.web.common.Bilingual.class})
class OpenCallControllerTest {

    @Autowired MockMvc mvc;

    @MockBean CallService calls;
    @MockBean CurrentUser currentUser;

    @Test
    void shows_the_explicit_appeal_decision_deadline_only_once() throws Exception {
        Call call = call(1L, "Конкурс");
        call.setAppealDecisionDeadline(Instant.parse("2030-06-02T12:00:00Z"));
        given(calls.openProgrammes()).willReturn(List.of(programme(5L, call, "Информатика")));

        String html = mvc.perform(get("/open-calls")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(html).containsOnlyOnce("02.06.2030");
    }

    @Test
    void an_anonymous_visitor_can_read_the_open_call_with_its_deadlines_and_programmes() throws Exception {
        Call call = call(1L, "Конкурс за докторски студии");
        given(calls.openProgrammes()).willReturn(List.of(programme(5L, call, "Информатика")));

        mvc.perform(get("/open-calls"))
                .andExpect(status().isOk())
                .andExpect(view().name("call/open"))
                .andExpect(content().string(containsString("Конкурс за докторски студии")))
                .andExpect(content().string(containsString("ФИНКИ, УКИМ")))
                // the five рокови of Art. 30, each rendered dd.MM.yyyy (midday UTC in the fixture)
                .andExpect(content().string(containsString("30.04.2030")))
                .andExpect(content().string(containsString("15.05.2030")))
                .andExpect(content().string(containsString("25.05.2030")))
                .andExpect(content().string(containsString("10.06.2030")))
                .andExpect(content().string(containsString("15.09.2030")))
                .andExpect(content().string(containsString("Просек и релевантност на истражувачкиот интерес.")))
                .andExpect(content().string(containsString("Информатика")))
                .andExpect(content().string(containsString("60000 MKD")))
                .andExpect(content().string(containsString("<td>10</td>")))
                .andExpect(content().string(containsString("<td>3</td>")));
    }

    @Test
    void an_anonymous_visitor_is_offered_to_apply_and_told_an_account_is_needed() throws Exception {
        given(calls.openProgrammes()).willReturn(List.of(programme(5L, call(1L, "Конкурс"), "Информатика")));

        mvc.perform(get("/open-calls"))
                .andExpect(status().isOk())
                // a link, not a form: it survives the detour through the login page
                .andExpect(content().string(containsString("href=\"/my/applications?programme=5\"")))
                .andExpect(content().string(containsString("За пријавување е потребна корисничка сметка.")));
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void a_candidate_gets_the_apply_link_without_the_sign_in_hint() throws Exception {
        given(calls.openProgrammes()).willReturn(List.of(programme(5L, call(1L, "Конкурс"), "Информатика")));

        mvc.perform(get("/open-calls"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/my/applications?programme=5\"")))
                .andExpect(content().string(not(containsString("За пријавување е потребна корисничка сметка."))));
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void staff_can_read_the_call_but_are_not_offered_to_apply() throws Exception {
        given(calls.openProgrammes()).willReturn(List.of(programme(5L, call(1L, "Конкурс"), "Информатика")));

        mvc.perform(get("/open-calls"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Информатика")))
                // /my/** is the candidate's; a link there would only lead staff to a 403
                .andExpect(content().string(not(containsString("/my/applications?programme="))));
    }

    @Test
    void programmes_are_grouped_under_their_call_not_listed_flat() throws Exception {
        Call first = call(1L, "Прв конкурс");
        Call second = call(2L, "Втор конкурс");
        // deliberately interleaved: grouping must not depend on the service's ordering
        given(calls.openProgrammes()).willReturn(List.of(
                programme(5L, first, "Информатика"),
                programme(7L, second, "Биоинформатика"),
                programme(6L, first, "Компјутерски науки")));

        String html = mvc.perform(get("/open-calls"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // one heading per конкурс, even though the first has two programmes
        assertThat(html.split("<h2>Прв конкурс</h2>", -1)).hasSize(2);
        assertThat(html.split("<h2>Втор конкурс</h2>", -1)).hasSize(2);
        // and each programme sits under its own конкурс, in the order the конкурс first appeared
        assertThat(html.indexOf("Прв конкурс")).isLessThan(html.indexOf("Информатика"));
        assertThat(html.indexOf("Компјутерски науки")).isLessThan(html.indexOf("Втор конкурс"));
        assertThat(html.indexOf("Втор конкурс")).isLessThan(html.indexOf("Биоинформатика"));
    }

    @Test
    void the_optional_parts_of_a_call_appear_only_when_they_are_filled_in() throws Exception {
        Call bare = call(1L, "Конкурс");
        bare.setSelectionCriteria(null);
        given(calls.openProgrammes()).willReturn(List.of(programme(5L, bare, "Информатика")));

        mvc.perform(get("/open-calls"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Просек и релевантност"))));

        Call full = call(2L, "Конкурс");
        full.setOtherElements("Интервју со кандидатите.");
        CallStudyProgram p = programme(6L, full, "Информатика");
        p.setAdmissionConditions("Положен приемен испит.");
        p.setAdditionalConditions("Објавен труд.");
        p.setOtherFees("Уписнина 3000 MKD.");
        given(calls.openProgrammes()).willReturn(List.of(p));

        mvc.perform(get("/open-calls"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Интервју со кандидатите.")))
                .andExpect(content().string(containsString("Положен приемен испит.")))
                .andExpect(content().string(containsString("Објавен труд.")))
                .andExpect(content().string(containsString("Уписнина 3000 MKD.")));
    }

    @Test
    void says_so_when_no_call_is_open() throws Exception {
        given(calls.openProgrammes()).willReturn(List.of());

        mvc.perform(get("/open-calls"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Во моментов нема конкурс отворен за пријавување.")))
                .andExpect(content().string(not(containsString("<table"))));
    }

    /** TX.19, Art. 20(1): in English the конкурс's own texts are English too, not only the chrome. */
    @Test
    void in_english_the_call_shows_its_english_version() throws Exception {
        Call call = call(1L, "Конкурс за докторски студии");
        call.setNameEn("Call for doctoral studies");
        call.setOrganizerUnitEn("FCSE, UKIM");
        call.setSelectionCriteriaEn("GPA and relevance of the research interest.");
        call.setOtherElements("Интервју со кандидатите.");
        call.setOtherElementsEn("An interview with the candidates.");
        CallStudyProgram p = programme(5L, call, "Информатика");
        p.getStudyProgram().setNameEn("Informatics");
        p.setAdmissionConditions("Положен приемен испит.");
        p.setAdmissionConditionsEn("An entrance exam passed.");
        given(calls.openProgrammes()).willReturn(List.of(p));

        String html = mvc.perform(get("/open-calls").param("lang", "en"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("Open calls", "<h2>Call for doctoral studies</h2>", "FCSE, UKIM",
                "GPA and relevance of the research interest.", "An interview with the candidates.",
                "Informatics", "An entrance exam passed.");
        assertThat(html).doesNotContain("Конкурс за докторски студии", "ФИНКИ, УКИМ", "Просек и релевантност",
                "Интервју", "Информатика", "Положен");
    }

    @Test
    void in_macedonian_the_english_version_is_not_shown() throws Exception {
        Call call = call(1L, "Конкурс за докторски студии");
        call.setNameEn("Call for doctoral studies");
        call.setSelectionCriteriaEn("GPA and relevance of the research interest.");
        given(calls.openProgrammes()).willReturn(List.of(programme(5L, call, "Информатика")));

        mvc.perform(get("/open-calls").param("lang", "mk"))
                .andExpect(content().string(containsString("Просек и релевантност на истражувачкиот интерес.")))
                .andExpect(content().string(not(containsString("GPA and relevance"))));
    }

    /** A конкурс published before V50 has no English version: show what there is, not nothing. */
    @Test
    void a_text_with_no_english_version_falls_back_to_macedonian() throws Exception {
        given(calls.openProgrammes()).willReturn(List.of(programme(5L, call(1L, "Конкурс"), "Информатика")));

        mvc.perform(get("/open-calls").param("lang", "en"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Просек и релевантност на истражувачкиот интерес.")))
                .andExpect(content().string(containsString("Информатика")));
    }

    // ---- fixtures -------------------------------------------------------------

    private static Call call(Long id, String name) {
        Call c = new Call();
        c.setId(id);
        c.setName(name);
        c.setAcademicYear("2030/2031");
        c.setOrganizerUnit("ФИНКИ, УКИМ");
        c.setSelectionCriteria("Просек и релевантност на истражувачкиот интерес.");
        c.setSubmissionDeadline(Instant.parse("2030-04-30T12:00:00Z"));
        c.setPreliminaryListDate(Instant.parse("2030-05-15T12:00:00Z"));
        c.setAppealDeadline(Instant.parse("2030-05-25T12:00:00Z"));
        c.setFinalListDate(Instant.parse("2030-06-10T12:00:00Z"));
        c.setEnrollmentDeadline(Instant.parse("2030-09-15T12:00:00Z"));
        return c;
    }

    private static CallStudyProgram programme(Long id, Call call, String name) {
        StudyProgram sp = new StudyProgram();
        sp.setCode("P" + id);
        sp.setName(name);
        sp.setDurationYears((short) 3);

        CallStudyProgram csp = new CallStudyProgram();
        csp.setId(id);
        csp.setCall(call);
        csp.setStudyProgram(sp);
        csp.setAvailableSlots(10);
        csp.setTuitionAmount(new BigDecimal("60000"));
        csp.setTuitionCurrency("MKD");
        return csp;
    }
}
