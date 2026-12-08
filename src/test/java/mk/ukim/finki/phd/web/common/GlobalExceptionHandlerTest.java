package mk.ukim.finki.phd.web.common;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.repository.common.StudyProgramRepository;
import mk.ukim.finki.phd.service.common.CallService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.admission.MentorService;
import mk.ukim.finki.phd.web.common.call.CallController;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.NoSuchElementException;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Whatever a controller does not catch must become a styled page with the right status,
 * not Spring's Whitelabel 500 — and must never show the exception's own text, which is
 * often a raw PostgreSQL message. Exercised through {@link CallController}, whose detail
 * page lets the service's exceptions through.
 */
@WebMvcTest(CallController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
@WithMockUser(username = "koordinator", roles = "COORDINATOR")
class GlobalExceptionHandlerTest {

    private static final String SECRET = "ERROR: relation call_secret_ck violated";

    @Autowired MockMvc mvc;

    @MockBean CallService calls;
    @MockBean MentorService mentors;
    @MockBean StudyProgramRepository studyPrograms;
    @MockBean CurrentUser currentUser;

    @Test
    void an_unknown_id_is_a_404() throws Exception {
        given(calls.call(99L)).willThrow(new IllegalArgumentException(SECRET));

        mvc.perform(get("/calls/99"))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error"))
                .andExpect(content().string(not(containsString(SECRET))));
    }

    @Test
    void a_missing_optional_is_a_404_too() throws Exception {
        given(calls.call(99L)).willThrow(new NoSuchElementException(SECRET));

        mvc.perform(get("/calls/99")).andExpect(status().isNotFound());
    }

    @Test
    void a_state_the_action_does_not_fit_is_a_409() throws Exception {
        given(calls.call(1L)).willThrow(new IllegalStateException(SECRET));

        mvc.perform(get("/calls/1"))
                .andExpect(status().isConflict())
                .andExpect(view().name("error"))
                .andExpect(content().string(not(containsString(SECRET))));
    }

    /** TX.13: a stale edit lost the race to someone else's — a conflict, not a server error. */
    @Test
    void a_stale_edit_is_a_409() throws Exception {
        given(calls.call(1L)).willThrow(new org.springframework.orm.ObjectOptimisticLockingFailureException(SECRET, null));

        mvc.perform(get("/calls/1"))
                .andExpect(status().isConflict())
                .andExpect(view().name("error"))
                .andExpect(content().string(not(containsString(SECRET))));
    }

    @Test
    void a_refused_transition_is_a_409() throws Exception {
        given(calls.call(1L)).willThrow(new TransitionNotAllowedException(SECRET, null));

        mvc.perform(get("/calls/1")).andExpect(status().isConflict());
    }

    @Test
    void a_database_refusal_is_a_409() throws Exception {
        given(calls.call(1L)).willThrow(new DataIntegrityViolationException(SECRET));

        mvc.perform(get("/calls/1"))
                .andExpect(status().isConflict())
                .andExpect(content().string(not(containsString(SECRET))));
    }

    @Test
    void a_malformed_id_is_a_400() throws Exception {
        mvc.perform(get("/calls/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(view().name("error"));
    }

    @Test
    void a_missing_form_field_is_a_400() throws Exception {
        mvc.perform(post("/calls/1/advance").with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(view().name("error"));
    }
}
