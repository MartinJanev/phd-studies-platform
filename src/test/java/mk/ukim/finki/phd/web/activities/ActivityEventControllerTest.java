package mk.ukim.finki.phd.web.activities;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.activities.ActivityDefinition;
import mk.ukim.finki.phd.model.activities.ActivityEvent;
import mk.ukim.finki.phd.model.enumerations.ActivityEventStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import mk.ukim.finki.phd.service.activities.ActivityEventService;
import mk.ukim.finki.phd.service.activities.ActivityEventService.Detail;
import mk.ukim.finki.phd.service.activities.ActivityMailService;
import mk.ukim.finki.phd.service.activities.ActivityMailService.Delivery;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.web.activities.coordinator.ActivityEventController;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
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

/** A42.1d: the organiser's Art. 42 screens, through the real templates and bundle. */
@WebMvcTest(ActivityEventController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
@WithMockUser(username = "koordinator", roles = "COORDINATOR")
class ActivityEventControllerTest {

    @Autowired MockMvc mvc;

    @MockBean ActivityEventService service;
    @MockBean ActivityMailService mail;
    @MockBean CurrentUser currentUser;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("koordinator");
        given(currentUser.role()).willReturn(Optional.of(ActorRole.COORDINATOR));
    }

    private static ActivityEvent konf1(String status) {
        ActivityDefinition d = new ActivityDefinition();
        d.setId(3L);
        d.setKind("CONFERENCE");
        d.setCode("КОНФ-1");
        d.setSemester((short) 2);
        d.setEcts(new BigDecimal("4"));
        ActivityEvent e = new ActivityEvent();
        e.setId(9L);
        e.setDefinition(d);
        e.setAcademicYear("2098/2099");
        e.setStatus(status);
        e.setSubmissionDeadline(Instant.parse("2098-03-01T22:59:00Z"));
        return e;
    }

    @Test
    void lists_events_and_obligations_for_the_actor() throws Exception {
        given(service.events(any(), any())).willReturn(List.of(konf1("OPEN")));
        given(service.definitions(any(), any())).willReturn(List.of(konf1("OPEN").getDefinition()));

        mvc.perform(get("/activities")).andExpect(status().isOk())
                .andExpect(content().string(containsString("КОНФ-1")))
                .andExpect(content().string(containsString("Отворен за пријавување")))
                .andExpect(content().string(containsString("Годишна конференција")))
                .andExpect(content().string(containsString("/activities/events/9")))
                .andExpect(content().string(not(containsString("??"))));
        then(service).should().events(ActorRole.COORDINATOR, "koordinator");
    }

    @Test
    void the_detail_offers_exactly_the_steps_the_database_grants() throws Exception {
        given(service.detail(eq(9L), any(), any()))
                .willReturn(new Detail(konf1("CLOSED"), List.of(ActivityEventStatus.SCHEDULED), List.of()));

        mvc.perform(get("/activities/events/9")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Закажи (датум и претставник од школата)")))
                .andExpect(content().string(containsString("name=\"schoolRepresentativeId\"")))
                .andExpect(content().string(not(containsString("value=\"ARCHIVED\""))))
                .andExpect(content().string(not(containsString("??"))));
    }

    /** L6: a step a V78 gate would refuse is explained and not offered; an ungated one stays usable. */
    @Test
    void a_gated_step_says_why_and_is_not_offered() throws Exception {
        given(service.detail(eq(9L), any(), any()))
                .willReturn(new Detail(konf1("HELD"), List.of(ActivityEventStatus.ARCHIVED), List.of(),
                        Map.of(ActivityEventStatus.ARCHIVED, "activity_event_minutes_signed_tg")));

        mvc.perform(get("/activities/events/9")).andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"ARCHIVED\"")))
                .andExpect(content().string(containsString("<p class=\"hint\">"
                        + "Конференцијата се архивира откако сите тројца членови ќе го потпишат записникот на секој кандидат.</p>")))
                .andExpect(content().string(containsString("disabled=\"disabled\"")))
                .andExpect(content().string(not(containsString("??"))));

        given(service.detail(eq(9L), any(), any()))
                .willReturn(new Detail(konf1("HELD"), List.of(ActivityEventStatus.ARCHIVED), List.of()));
        mvc.perform(get("/activities/events/9")).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("disabled=\"disabled\""))));
    }

    private void eventIn(String status) {
        given(service.detail(eq(9L), any(), any())).willReturn(new Detail(konf1(status), List.of(), List.of()));
    }

    @Test
    void the_detail_shows_how_the_event_s_mails_were_delivered() throws Exception {
        eventIn("OPEN");
        given(mail.deliveries(9L, ActorRole.COORDINATOR, "koordinator")).willReturn(List.of(
                new Delivery("Ана Стојанова", "ana@example.mk", "event-open", "FAILED", 10, null, null)));

        String page = mvc.perform(get("/activities/events/9")).andExpect(status().isOk())
                .andExpect(content().string(containsString("ana@example.mk")))
                .andExpect(content().string(containsString("Неуспешна, обиди: 10")))
                .andExpect(content().string(not(containsString("??")))).andReturn().getResponse().getContentAsString();
        assertThat(page.split("/activities/mentors-without-account", -1)).as("in the menu and beside the mails").hasSize(3);
    }

    /** A42.2f: О12 is made after the deadline, and only for a conference (diagram A.1). */
    @Test
    void a_closed_conference_links_its_o12_and_an_open_one_does_not() throws Exception {
        eventIn("CLOSED");
        mvc.perform(get("/activities/events/9")).andExpect(content().string(containsString("/activities/events/9/o12")));
        eventIn("OPEN");
        mvc.perform(get("/activities/events/9")).andExpect(content().string(not(containsString("/o12"))));
        ActivityEvent seminar = konf1("CLOSED");
        seminar.getDefinition().setKind("SEMINAR");
        given(service.detail(eq(9L), any(), any())).willReturn(new Detail(seminar, List.of(), List.of()));
        mvc.perform(get("/activities/events/9")).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/o12"))));
    }

    @Test
    void a_draft_has_no_mail_section() throws Exception {
        eventIn("DRAFT");
        mvc.perform(get("/activities/events/9")).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("За овој настан нема"))));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void the_council_sees_the_mails_but_no_link_to_a_page_it_may_not_open() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.SP_COUNCIL));
        eventIn("OPEN");
        mvc.perform(get("/activities/events/9")).andExpect(status().isOk())
                .andExpect(content().string(containsString("За овој настан нема")))
                .andExpect(content().string(not(containsString("/activities/mentors-without-account"))));
    }

    // ---- V80: extending the deadline --------------------------------------------------

    @Test
    void an_open_event_offers_to_extend_its_deadline_and_lists_the_extensions() throws Exception {
        given(service.detail(eq(9L), any(), any())).willReturn(
                new Detail(konf1("OPEN"), List.of(ActivityEventStatus.CLOSED), List.of(), Map.of(), List.of(), true));
        mvc.perform(get("/activities/events/9")).andExpect(status().isOk())
                .andExpect(content().string(containsString("action=\"/activities/events/9/deadline\"")))
                .andExpect(content().string(containsString("Продолжи го рокот")))
                .andExpect(content().string(containsString("min=\"")))
                .andExpect(content().string(not(containsString("Продолжувања на рокот"))))
                .andExpect(content().string(not(containsString("??"))));
    }

    @Test
    void a_closed_event_offers_no_extension() throws Exception {
        eventIn("CLOSED");
        mvc.perform(get("/activities/events/9")).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/activities/events/9/deadline"))));
    }

    @Test
    void the_extension_is_posted_with_the_new_deadline_and_its_reason() throws Exception {
        mvc.perform(post("/activities/events/9/deadline").with(csrf())
                        .param("submissionDeadline", "2098-03-15T23:59").param("note", "Барање од студентите"))
                .andExpect(redirectedUrl("/activities/events/9"))
                .andExpect(flash().attribute("noticeKey", "activities.notice.extended"));
        then(service).should().extendDeadline(eq(9L),
                eq(java.time.LocalDateTime.parse("2098-03-15T23:59").atZone(java.time.ZoneId.systemDefault()).toInstant()),
                eq("Барање од студентите"), eq(ActorRole.COORDINATOR), eq("koordinator"));
    }

    @Test
    void a_refused_extension_says_why() throws Exception {
        willThrow(new IllegalStateException("activities.error.extend.notOpen"))
                .given(service).extendDeadline(eq(9L), any(), any(), any(), any());
        mvc.perform(post("/activities/events/9/deadline").with(csrf()).param("submissionDeadline", "2098-03-15T23:59"))
                .andExpect(flash().attribute("errorKey", "activities.error.extend.notOpen"));
    }

    @Test
    void an_organiser_without_a_programme_is_forbidden() throws Exception {
        given(service.detail(eq(9L), any(), any())).willThrow(new AccessDeniedException("no programme"));
        mvc.perform(get("/activities/events/9")).andExpect(status().isForbidden());
    }

    @Test
    void opening_passes_the_deadline_and_the_actor() throws Exception {
        mvc.perform(post("/activities/events/9/step").with(csrf())
                        .param("to", "OPEN").param("submissionDeadline", "2098-03-01T23:59"))
                .andExpect(redirectedUrl("/activities/events/9"))
                .andExpect(flash().attribute("noticeKey", "activities.notice.stepped"));
        then(service).should().step(eq(9L), eq(ActivityEventStatus.OPEN), any(), eq(ActorRole.COORDINATOR), eq("koordinator"));
    }

    @Test
    void a_refused_step_says_what_to_check() throws Exception {
        willThrow(new TransitionNotAllowedException("guard", new RuntimeException("x")))
                .given(service).step(any(), any(), any(), any(), any());
        mvc.perform(post("/activities/events/9/step").with(csrf()).param("to", "PUBLISHED"))
                .andExpect(flash().attribute("errorKey", "activities.error.step"));
    }

    @Test
    void a_malformed_year_names_the_constraint() throws Exception {
        willThrow(new RuntimeException("violates check constraint \"activity_event_year_ck\""))
                .given(service).editDraft(any(), any(), any(), any());
        mvc.perform(post("/activities/events/9/edit").with(csrf()).param("academicYear", "2098"))
                .andExpect(flash().attribute("errorKey", "constraint.activity_event_year_ck"));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void the_council_is_let_in() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.SP_COUNCIL));
        mvc.perform(get("/activities")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void a_candidate_is_kept_out() throws Exception {
        mvc.perform(get("/activities")).andExpect(status().isForbidden());
    }

    @Test
    void a_post_without_csrf_is_refused() throws Exception {
        mvc.perform(post("/activities/events/9/step").param("to", "OPEN")).andExpect(status().isForbidden());
    }
}
