package mk.ukim.finki.phd.web.activities;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.activities.ActivityDefinition;
import mk.ukim.finki.phd.model.activities.ActivityEvent;
import mk.ukim.finki.phd.model.enumerations.ActivitySubmissionStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.service.activities.ConferenceSessionService;
import mk.ukim.finki.phd.service.activities.ConferenceSessionService.AgendaItem;
import mk.ukim.finki.phd.service.activities.ConferenceSessionService.Minutes;
import mk.ukim.finki.phd.service.activities.ConferenceSessionService.Session;
import mk.ukim.finki.phd.service.activities.ConferenceSessionService.Signer;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.web.activities.commission.ConferenceSessionController;
import mk.ukim.finki.phd.web.activities.student.MyConferenceMinutesController;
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
import java.util.Optional;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/** A42.5b/c: the session and записник screens. Who may do what is the service's; here, the URL gate and the wiring. */
@WebMvcTest({ConferenceSessionController.class, MyConferenceMinutesController.class})
@Import({SecurityConfig.class, ErrorKeys.class})
@WithMockUser(username = "strucen", roles = "DOCTORAL_BOARD")
class ConferenceSessionControllerTest {

    @Autowired MockMvc mvc;

    @MockBean ConferenceSessionService service;
    @MockBean CurrentUser currentUser;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("strucen");
        given(currentUser.role()).willReturn(Optional.of(ActorRole.DOCTORAL_BOARD));
    }

    private static Session session(List<String> recordable, boolean maySign) {
        ActivityDefinition d = new ActivityDefinition();
        d.setCode("КОНФ-1");
        d.setKind("CONFERENCE");
        ActivityEvent e = new ActivityEvent();
        e.setId(9L);
        e.setDefinition(d);
        e.setAcademicYear("2098/2099");
        e.setStatus("PUBLISHED");
        e.setHeldOn(Instant.parse("2098-04-01T08:00:00Z"));
        e.setVenue("ФИНКИ");
        List<Signer> members = List.of(new Signer(20L, "Ана А", "MENTOR", "MENTOR", Instant.parse("2098-04-01T09:00:00Z")),
                new Signer(30L, "Стручен", "DOCTORAL_BOARD", "SCHOOL", null));
        return new Session(e, true, false, List.of(
                new AgendaItem(5L, (short) 1, "Марко Николов", "Преглед", "ACCEPTED", true, true, members,
                        "PASSED", null, "Ана А", "MENTOR", Instant.parse("2098-04-01T08:50:00Z"), 3, recordable, maySign),
                new AgendaItem(6L, (short) 2, "Ива Ивановска", "Друг труд", "ACCEPTED", false, false, List.of(),
                        null, null, null, null, null, null, List.of(), false)),
                false, false);
    }

    @Test
    void the_school_representative_opens_the_list_and_the_session() throws Exception {
        given(service.sessions(ActorRole.DOCTORAL_BOARD, "strucen")).willReturn(List.of(
                new ConferenceSessionService.SessionRow(9L, "КОНФ-1", "INF", "2098/2099", null, "ФИНКИ", "PUBLISHED")));
        mvc.perform(get("/commissions/sessions")).andExpect(status().isOk()).andExpect(view().name("commissions/sessions"));

        given(service.session(9L, ActorRole.DOCTORAL_BOARD, "strucen")).willReturn(session(List.of("PASSED", "NOT_PASSED"), true));
        mvc.perform(get("/commissions/sessions/9"))
                .andExpect(status().isOk())
                .andExpect(view().name("commissions/session"))
                .andExpect(content().string(allOf(
                        containsString("/commissions/sessions/9/submissions/5/outcome"),
                        containsString("/commissions/sessions/9/submissions/5/sign"),
                        containsString("Ива Ивановска"),
                        not(containsString("/commissions/sessions/9/submissions/6/outcome")),
                        not(containsString("/commissions/sessions/9/held")))));
    }

    @Test
    void a_member_who_may_not_act_gets_no_forms() throws Exception {
        given(service.session(9L, ActorRole.DOCTORAL_BOARD, "strucen")).willReturn(session(List.of(), false));
        mvc.perform(get("/commissions/sessions/9"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        not(containsString("/submissions/5/outcome")), not(containsString("/submissions/5/sign")))));
    }

    @Test
    void recording_and_signing_go_to_the_service_with_the_acting_role() throws Exception {
        mvc.perform(post("/commissions/sessions/9/submissions/5/outcome").param("outcome", "NOT_PASSED").param("version", "3")
                        .param("note", "Не се појави.").with(csrf()))
                .andExpect(redirectedUrl("/commissions/sessions/9"))
                .andExpect(flash().attribute("noticeKey", "session.notice.recorded"));
        verify(service).record(9L, 5L, ActivitySubmissionStatus.NOT_PASSED, "Не се појави.", 3, ActorRole.DOCTORAL_BOARD, "strucen");

        mvc.perform(post("/commissions/sessions/9/submissions/5/sign").param("version", "3").with(csrf()))
                .andExpect(flash().attribute("noticeKey", "session.notice.signed"));
        verify(service).sign(9L, 5L, 3, ActorRole.DOCTORAL_BOARD, "strucen");
    }

    @Test
    void a_refusal_is_shown_as_its_key_not_the_exception_text() throws Exception {
        willThrow(new IllegalStateException("session.refusal.SESSION_CLOSED"))
                .given(service).record(anyLong(), anyLong(), any(), any(), any(), any(), anyString());
        mvc.perform(post("/commissions/sessions/9/submissions/5/outcome").param("outcome", "PASSED").with(csrf()))
                .andExpect(flash().attribute("errorKey", "session.refusal.SESSION_CLOSED"));

        willThrow(new AccessDeniedException("not on this commission")).given(service).sign(anyLong(), anyLong(), anyInt(), any(), anyString());
        mvc.perform(post("/commissions/sessions/9/submissions/5/sign").param("version", "3").with(csrf()))
                .andExpect(flash().attribute("errorKey", "session.error.sign"));
    }

    @Test
    void the_minutes_render_the_persisted_outcome_and_signatures() throws Exception {
        given(service.minutes(5L, ActorRole.DOCTORAL_BOARD, "strucen")).willReturn(new Minutes(5L, "Информатика", "КОНФ-1",
                (short) 1, (short) 2, new BigDecimal("4.0"), "2098/2099", Instant.parse("2098-04-01T08:00:00Z"), "ФИНКИ",
                "Марко Николов", "M-1", "Преглед", (short) 1, "PASSED", null, "Ана А", Instant.parse("2098-04-01T08:50:00Z"),
                List.of(new Signer(20L, "Ана А", "MENTOR", "MENTOR", Instant.parse("2098-04-01T09:00:00Z"))),
                false, null, true, List.of()));
        mvc.perform(get("/commissions/minutes/5"))
                .andExpect(status().isOk())
                .andExpect(view().name("commissions/minutes"))
                .andExpect(content().string(allOf(containsString("M-1"), containsString("data-print"),
                        containsString("minutes-draft"), containsString("<section class=\"no-print\">"))));
    }

    /** M1: the student's copy carries no internal history section. */
    @Test
    @WithMockUser(username = "marko", roles = "CANDIDATE")
    void the_students_copy_of_the_minutes_has_no_history_section() throws Exception {
        given(currentUser.requireUsername()).willReturn("marko");
        given(service.minutes(5L, ActorRole.CANDIDATE, "marko")).willReturn(new Minutes(5L, "Информатика", "КОНФ-1",
                (short) 1, (short) 2, new BigDecimal("4.0"), "2098/2099", Instant.parse("2098-04-01T08:00:00Z"), "ФИНКИ",
                "Марко Николов", "M-1", "Преглед", null, "PASSED", null, "Ана А", Instant.parse("2098-04-01T08:50:00Z"),
                List.of(new Signer(20L, "Ана А", "MENTOR", "MENTOR", Instant.parse("2098-04-01T09:00:00Z"))),
                true, Instant.parse("2098-04-01T10:00:00Z"), false, List.of()));
        mvc.perform(get("/my/activities/5/minutes"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("M-1"),
                        not(containsString("<section class=\"no-print\">")), not(containsString("minutes-draft")))));
    }

    /** H1: each form posts back the version of the record the member read. */
    @Test
    void the_record_and_sign_forms_carry_the_version_read() throws Exception {
        given(service.session(9L, ActorRole.DOCTORAL_BOARD, "strucen")).willReturn(session(List.of("PASSED", "NOT_PASSED"), true));
        mvc.perform(get("/commissions/sessions/9"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"version\" value=\"3\"")));
    }

    @Test
    void a_sign_without_a_version_is_not_taken() throws Exception {
        mvc.perform(post("/commissions/sessions/9/submissions/5/sign").with(csrf()))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    // ---- the URL gate (SecurityConfig) -----------------------------------------------

    @Test
    @WithMockUser(username = "marko", roles = "CANDIDATE")
    void a_student_is_kept_out_of_the_session_reads_and_writes() throws Exception {
        mvc.perform(get("/commissions/sessions")).andExpect(status().isForbidden());
        mvc.perform(get("/commissions/sessions/9")).andExpect(status().isForbidden());
        mvc.perform(get("/commissions/minutes/5")).andExpect(status().isForbidden());
        mvc.perform(post("/commissions/sessions/9/submissions/5/outcome").param("outcome", "PASSED").with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/commissions/sessions/9/submissions/5/sign").with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post("/commissions/sessions/9/held").with(csrf())).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void the_admin_office_is_kept_out() throws Exception {
        mvc.perform(get("/commissions/sessions/9")).andExpect(status().isForbidden());
        mvc.perform(post("/commissions/sessions/9/held").with(csrf())).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    /** The new rule admits DOCTORAL_BOARD to sessions only, not to the commission screens (A42.3e). */
    @Test
    void the_board_member_is_still_kept_out_of_the_commission_screens() throws Exception {
        mvc.perform(get("/commissions")).andExpect(status().isForbidden());
        mvc.perform(get("/commissions/submissions/5")).andExpect(status().isForbidden());
    }

    @Test
    void the_service_refusing_a_read_answers_403() throws Exception {
        given(service.session(9L, ActorRole.DOCTORAL_BOARD, "strucen")).willThrow(new AccessDeniedException("not yours"));
        mvc.perform(get("/commissions/sessions/9")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "marko", roles = "CANDIDATE")
    void the_student_reads_their_own_minutes_as_candidate() throws Exception {
        given(currentUser.requireUsername()).willReturn("marko");
        given(service.minutes(5L, ActorRole.CANDIDATE, "marko")).willThrow(new AccessDeniedException("not theirs"));
        mvc.perform(get("/my/activities/5/minutes")).andExpect(status().isForbidden());
        verify(service).minutes(5L, ActorRole.CANDIDATE, "marko");
    }

    @Test
    void staff_do_not_use_the_students_minutes_url() throws Exception {
        mvc.perform(get("/my/activities/5/minutes")).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }
}
