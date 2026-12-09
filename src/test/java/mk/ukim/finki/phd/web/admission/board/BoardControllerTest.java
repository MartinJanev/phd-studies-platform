package mk.ukim.finki.phd.web.admission.board;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.admission.AdmissionList;
import mk.ukim.finki.phd.model.admission.AdmissionListEntry;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.exceptions.FinalListNotReadyException;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.service.admission.FinalListService;
import mk.ukim.finki.phd.service.common.CallService;
import mk.ukim.finki.phd.service.common.CurrentUser;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * The Стручен совет's screens (Art. 29), rendered through the real templates and bundle. The
 * detail screen has three states — not yet confirmed, confirmed, published — and each offers a
 * different act, so each is rendered here.
 */
@WebMvcTest(BoardController.class)
@Import(SecurityConfig.class)
@WithMockUser(username = "odbor", roles = "DOCTORAL_BOARD")
class BoardControllerTest {

    @Autowired MockMvc mvc;

    @MockBean CallService calls;
    @MockBean FinalListService finalLists;
    @MockBean ApplicationRepository applications;
    @MockBean CurrentUser currentUser;
    /** RC.12: the board confirms each programme's mentor list (Art. 8). */
    @MockBean mk.ukim.finki.phd.service.admission.MentorService mentors;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("odbor");
        given(currentUser.role()).willReturn(Optional.of(ActorRole.DOCTORAL_BOARD));
        given(calls.callStudyProgram(5L)).willReturn(programme());
    }

    // ---- the list of programmes ---------------------------------------------

    @Test
    void the_bare_board_url_goes_to_the_programmes() throws Exception {
        mvc.perform(get("/board")).andExpect(redirectedUrl("/board/programmes"));
    }

    @Test
    void lists_every_programme_under_its_call_with_a_link_to_open_it() throws Exception {
        Call call = call();
        given(calls.allCalls()).willReturn(List.of(call));
        given(calls.programmesOf(1L)).willReturn(List.of(programme()));

        mvc.perform(get("/board/programmes"))
                .andExpect(status().isOk())
                .andExpect(view().name("board/index"))
                .andExpect(content().string(containsString("Конкурс за докторски студии (2026/2027)")))
                .andExpect(content().string(containsString("Информатика")))
                .andExpect(content().string(containsString("/board/programmes/5")));
    }

    @Test
    void a_call_without_programmes_says_so_instead_of_showing_an_empty_table() throws Exception {
        given(calls.allCalls()).willReturn(List.of(call()));
        given(calls.programmesOf(1L)).willReturn(List.of());

        mvc.perform(get("/board/programmes"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Нема додадени студиски програми.")))
                .andExpect(content().string(not(containsString("/board/programmes/5"))));
    }

    @Test
    void says_so_when_there_is_no_call_at_all() throws Exception {
        given(calls.allCalls()).willReturn(List.of());

        mvc.perform(get("/board/programmes"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(
                        "Нема студиски програми на кои може да се утврди конечна листа.")));
    }

    // ---- one programme: before the final list is confirmed --------------------

    @Test
    void before_confirmation_it_previews_the_preliminary_outcomes_and_offers_to_confirm() throws Exception {
        given(finalLists.getFinalList(5L)).willReturn(Optional.empty());
        given(finalLists.blockingCandidatures(5L)).willReturn(Map.of());
        given(finalLists.getPreliminaryAccepted(5L)).willReturn(List.of(application("INF-2026-AAAAAA")));
        given(applications.findByCallStudyProgramIdAndStatus(5L, "PRELIMINARY_REJECTED"))
                .willReturn(List.of(application("INF-2026-BBBBBB")));
        given(applications.findByCallStudyProgramIdAndStatus(5L, "INELIGIBLE"))
                .willReturn(List.of(application("INF-2026-CCCCCC")));

        mvc.perform(get("/board/programmes/5"))
                .andExpect(status().isOk())
                .andExpect(view().name("board/detail"))
                .andExpect(content().string(containsString("Прелиминарни листи")))
                .andExpect(content().string(containsString("INF-2026-AAAAAA")))
                .andExpect(content().string(containsString("INF-2026-BBBBBB")))
                .andExpect(content().string(containsString("INF-2026-CCCCCC")))
                .andExpect(content().string(containsString("/board/programmes/5/confirm")))
                // publishing is a later act, on a list that does not exist yet
                .andExpect(content().string(not(containsString("/board/programmes/5/publish"))));
    }

    /** Art. 28 → 29: приговори are decided before the конечна листа. */
    @Test
    void an_undecided_appeal_is_named_and_the_confirm_button_is_withheld() throws Exception {
        given(finalLists.getFinalList(5L)).willReturn(Optional.empty());
        given(finalLists.blockingCandidatures(5L)).willReturn(Map.of("APPEAL_SUBMITTED", 2L));

        mvc.perform(get("/board/programmes/5"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("приговорите се решаваат пред конечната листа")))
                .andExpect(content().string(containsString("Поднесен приговор")))
                .andExpect(content().string(containsString("<strong>2</strong>")))
                .andExpect(content().string(not(containsString("/board/programmes/5/confirm"))));
    }

    // ---- one programme: confirmed, then published ---------------------------

    @Test
    void a_confirmed_list_shows_rank_and_code_and_offers_to_publish() throws Exception {
        AdmissionList list = finalList(false);
        given(finalLists.getFinalList(5L)).willReturn(Optional.of(list));
        given(finalLists.getFinalListEntries(9L)).willReturn(List.of(entry("INF-2026-AAAAAA", 1)));
        given(applications.findByCallStudyProgramIdAndStatus(5L, "FINAL_REJECTED"))
                .willReturn(List.of(application("INF-2026-BBBBBB")));

        mvc.perform(get("/board/programmes/5"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Конечно примени")))
                .andExpect(content().string(containsString("INF-2026-AAAAAA")))
                .andExpect(content().string(containsString("<td>1</td>")))
                .andExpect(content().string(containsString("Конечно одбиени")))
                .andExpect(content().string(containsString("INF-2026-BBBBBB")))
                .andExpect(content().string(containsString("/board/programmes/5/publish")))
                // confirmed once — the act is not offered a second time
                .andExpect(content().string(not(containsString("/board/programmes/5/confirm"))));
    }

    /** Art. 29(3): a published конечна листа is public and does not change. */
    @Test
    void a_published_list_names_when_and_by_whom_and_offers_nothing_more() throws Exception {
        given(finalLists.getFinalList(5L)).willReturn(Optional.of(finalList(true)));
        given(finalLists.getFinalListEntries(9L)).willReturn(List.of());
        given(applications.findByCallStudyProgramIdAndStatus(5L, "FINAL_REJECTED")).willReturn(List.of());

        mvc.perform(get("/board/programmes/5"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Конечната листа е објавена.")))
                // midday UTC, so the date is the same wherever the build runs
                .andExpect(content().string(containsString("10.02.2027")))
                .andExpect(content().string(containsString("<span>odbor</span>")))
                .andExpect(content().string(not(containsString("/board/programmes/5/publish"))))
                .andExpect(content().string(not(containsString("/board/programmes/5/confirm"))));
    }

    // ---- confirming -----------------------------------------------------------

    @Test
    void confirming_acts_as_the_logged_in_user_in_their_current_role() throws Exception {
        mvc.perform(post("/board/programmes/5/confirm").with(csrf()))
                .andExpect(redirectedUrl("/board/programmes/5"))
                .andExpect(flash().attribute("noticeKey", "board.finalListConfirmed"));

        // role and user come from CurrentUser, never from the request (conventions §1.2)
        then(finalLists).should().confirmFinalList(5L, ActorRole.DOCTORAL_BOARD, "odbor");
    }

    @Test
    void confirming_too_early_is_reported_as_not_ready() throws Exception {
        willThrow(new FinalListNotReadyException(Map.of("APPEAL_SUBMITTED", 1L)))
                .given(finalLists).confirmFinalList(anyLong(), any(), anyString());

        mvc.perform(post("/board/programmes/5/confirm").with(csrf()))
                .andExpect(redirectedUrl("/board/programmes/5"))
                .andExpect(flash().attribute("errorKey", "board.error.notReady"));
    }

    @Test
    void confirming_twice_is_reported_as_already_confirmed() throws Exception {
        willThrow(new IllegalStateException("already confirmed"))
                .given(finalLists).confirmFinalList(anyLong(), any(), anyString());

        mvc.perform(post("/board/programmes/5/confirm").with(csrf()))
                .andExpect(flash().attribute("errorKey", "board.error.alreadyConfirmed"));
    }

    @Test
    void a_transition_the_database_refuses_is_reported_not_thrown() throws Exception {
        willThrow(new TransitionNotAllowedException("illegal transition", null))
                .given(finalLists).confirmFinalList(anyLong(), any(), anyString());

        mvc.perform(post("/board/programmes/5/confirm").with(csrf()))
                .andExpect(redirectedUrl("/board/programmes/5"))
                .andExpect(flash().attribute("errorKey", "board.error.transition"));
    }

    // ---- publishing -----------------------------------------------------------

    @Test
    void publishing_records_who_published() throws Exception {
        mvc.perform(post("/board/programmes/5/publish").with(csrf()))
                .andExpect(redirectedUrl("/board/programmes/5"))
                .andExpect(flash().attribute("noticeKey", "board.finalListPublished"));

        then(finalLists).should().publishFinalList(5L, "odbor");
    }

    @Test
    void publishing_twice_is_reported_as_already_published() throws Exception {
        willThrow(new IllegalStateException("already published"))
                .given(finalLists).publishFinalList(anyLong(), anyString());

        mvc.perform(post("/board/programmes/5/publish").with(csrf()))
                .andExpect(redirectedUrl("/board/programmes/5"))
                .andExpect(flash().attribute("errorKey", "board.error.alreadyPublished"));
    }

    /** Every key the controller can flash has to exist, or the page dies on the redirect. */
    @Test
    void every_flashed_message_renders_on_the_detail_screen() throws Exception {
        given(finalLists.getFinalList(5L)).willReturn(Optional.empty());
        given(finalLists.blockingCandidatures(5L)).willReturn(Map.of());

        Map<String, String> errors = Map.of(
                "board.error.alreadyConfirmed", "Конечната листа е веќе утврдена.",
                "board.error.alreadyPublished", "Конечната листа е веќе објавена.",
                "board.error.transition", "Не е дозволена промената на статус.");
        for (var e : errors.entrySet()) {
            mvc.perform(get("/board/programmes/5").flashAttr("errorKey", e.getKey()))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString(e.getValue())));
        }
        mvc.perform(get("/board/programmes/5").flashAttr("noticeKey", "board.finalListConfirmed"))
                .andExpect(content().string(containsString("Конечната листа е утврдена.")));
    }

    // ---- the outer gate -------------------------------------------------------

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void the_programme_council_cannot_reach_the_boards_screens() throws Exception {
        // Art. 29(2): the конечна листа is the Стручен совет's, not the совет на програмата's.
        mvc.perform(get("/board/programmes")).andExpect(status().isForbidden());
        mvc.perform(post("/board/programmes/5/confirm").with(csrf())).andExpect(status().isForbidden());

        then(finalLists).should(never()).confirmFinalList(anyLong(), any(), anyString());
    }

    @Test
    void a_post_without_the_csrf_token_is_refused() throws Exception {
        mvc.perform(post("/board/programmes/5/publish")).andExpect(status().isForbidden());

        then(finalLists).should(never()).publishFinalList(anyLong(), anyString());
    }

    // ---- fixtures -------------------------------------------------------------

    private static Call call() {
        Call c = new Call();
        c.setId(1L);
        c.setName("Конкурс за докторски студии");
        c.setAcademicYear("2026/2027");
        return c;
    }

    private static CallStudyProgram programme() {
        StudyProgram sp = new StudyProgram();
        sp.setCode("INF");
        sp.setName("Информатика");

        CallStudyProgram csp = new CallStudyProgram();
        csp.setId(5L);
        csp.setCall(call());
        csp.setStudyProgram(sp);
        csp.setAvailableSlots(10);
        return csp;
    }

    private static Application application(String code) {
        Application a = new Application();
        a.setApplicationCode(code);
        return a;
    }

    private static AdmissionListEntry entry(String code, int rank) {
        AdmissionListEntry e = new AdmissionListEntry();
        e.setApplication(application(code));
        e.setRank(rank);
        return e;
    }

    private static AdmissionList finalList(boolean published) {
        AdmissionList list = new AdmissionList();
        list.setId(9L);
        list.setListType("FINAL");
        list.setPublished(published);
        if (published) {
            list.setPublishedAt(Instant.parse("2027-02-10T12:00:00Z"));
            list.setPublishedBy("odbor");
        }
        return list;
    }
}
