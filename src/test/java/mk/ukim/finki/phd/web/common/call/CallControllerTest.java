package mk.ukim.finki.phd.web.common.call;

import mk.ukim.finki.phd.web.common.ErrorKeys;
import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.repository.common.StudyProgramRepository;
import mk.ukim.finki.phd.service.common.CallService;
import mk.ukim.finki.phd.service.admission.MentorService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The конкурс form now posts dd.MM.yyyy rather than the ISO yyyy-MM-dd that
 * {@code <input type="date">} produced, because that control's display format follows the
 * browser locale and cannot be set by the page. Eight inputs across three forms changed
 * shape; these tests pin the wire format so it cannot drift back unnoticed.
 */
@WebMvcTest(CallController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
class CallControllerTest {

    @Autowired MockMvc mvc;

    @MockBean CallService calls;
    @MockBean MentorService mentors;
    @MockBean StudyProgramRepository studyPrograms;
    // GlobalModelAttributes puts the current user on every model, so a @WebMvcTest slice
    // needs it even for a controller that does not use it.
    @MockBean mk.ukim.finki.phd.service.common.CurrentUser currentUser;

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void the_form_posts_dd_mm_yyyy_and_it_binds() throws Exception {
        Call created = new Call();
        created.setId(7L);
        given(calls.createCall(anyString(), anyString(), any(), anyString(), any(),
                any(), any(), any(), any(), any(), any())).willReturn(created);

        mvc.perform(post("/calls").with(csrf())
                        .param("academicYear", "2030/2031")
                        .param("name", "Конкурс")
                        .param("organizerUnit", "ФИНКИ, УКИМ")
                        .param("teachingStartsOn", "01.10.2030")
                        .param("submissionDeadline", "30.04.2030")
                        .param("preliminaryListDate", "15.05.2030")
                        .param("appealDeadline", "25.05.2030")
                        .param("appealDecisionDeadline", "05.06.2030")
                        .param("finalListDate", "10.06.2030")
                        .param("enrollmentDeadline", "15.09.2030"))
                .andExpect(status().is3xxRedirection());

        ArgumentCaptor<LocalDate> teaching = ArgumentCaptor.forClass(LocalDate.class);
        then(calls).should().createCall(anyString(), anyString(), any(), anyString(),
                teaching.capture(), any(), any(), any(), any(), any(), any());
        // 01.10.2030 is the first of October, not the tenth of January — the ambiguity this
        // whole change exists to remove.
        assertThat(teaching.getValue()).isEqualTo(LocalDate.of(2030, 10, 1));
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void a_violated_deadline_order_gets_a_message_not_raw_constraint_text() throws Exception {
        // The picker greys these dates out, but a typed date or a client with JavaScript off
        // still reaches the database — so the refusal has to be legible when it does.
        willThrow(new DataIntegrityViolationException(
                "ERROR: new row violates check constraint \"call_deadline_order_ck\""))
                .given(calls).createCall(anyString(), anyString(), any(), anyString(), any(),
                        any(), any(), any(), any(), any(), any());

        mvc.perform(post("/calls").with(csrf())
                        .param("academicYear", "2030/2031")
                        .param("name", "Конкурс")
                        .param("organizerUnit", "ФИНКИ, УКИМ")
                        .param("teachingStartsOn", "01.10.2030")
                        .param("submissionDeadline", "30.04.2030")
                        .param("preliminaryListDate", "20.09.2030")
                        .param("appealDeadline", "15.09.2030")
                        .param("appealDecisionDeadline", "16.09.2030")
                        .param("finalListDate", "10.06.2030")
                        .param("enrollmentDeadline", "15.09.2030"))
                .andExpect(flash().attribute("errorKey", "constraint.call_deadline_order_ck"));
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void only_a_draft_offers_a_delete_button() throws Exception {
        Call draft = call(1L, "2030/2031", "DRAFT");
        Call published = call(2L, "2031/2032", "PUBLISHED");
        given(calls.allCalls()).willReturn(List.of(draft, published));

        String html = mvc.perform(get("/calls"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("/calls/1/delete");
        // A published конкурс is the instrument everything else cites; V20 refuses the delete
        // outright, and the screen should not offer what the database will refuse.
        assertThat(html).doesNotContain("/calls/2/delete");
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void every_lifecycle_step_asks_first_because_none_of_them_can_be_undone() throws Exception {
        // V15 permits four forward steps and no reversals, with no override hatch — so each of
        // these buttons is a cliff. Archiving by accident cost a DISABLE TRIGGER to undo.
        Call draft = call(1L, "2030/2031", "DRAFT");
        given(calls.call(1L)).willReturn(draft);
        given(calls.programmesOf(1L)).willReturn(List.of());
        given(calls.nextStatus("DRAFT")).willReturn("PUBLISHED");
        given(studyPrograms.findAll()).willReturn(List.of());

        mvc.perform(get("/calls/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("onsubmit")))
                // and the wording is specific to the step, not a generic "are you sure"
                .andExpect(content().string(org.hamcrest.Matchers.containsString("јавен акт")));
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void deleting_a_published_call_reports_why_rather_than_a_constraint_violation() throws Exception {
        willThrow(mk.ukim.finki.phd.model.exceptions.CallNotDeletableException.alreadyPublished("PUBLISHED"))
                .given(calls).deleteDraft(2L);

        mvc.perform(post("/calls/2/delete").with(csrf()))
                .andExpect(flash().attribute("errorKey", "calls.error.deletePublished"));
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void the_form_wires_the_picker_to_the_deadline_chain() throws Exception {
        given(calls.allCalls()).willReturn(List.of());

        mvc.perform(get("/calls"))
                .andExpect(status().isOk())
                // The chain is what lets the picker grey out a date that would break the order.
                // teachingStartsOn closes the window at the top: that one is picker guidance,
                // not a database rule — nothing in the Правилник puts the deadlines before the
                // start of teaching, so it is not greyed out as if it were law elsewhere.
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "data-chain=\"submissionDeadline|preliminaryListDate|appealDeadline|appealDecisionDeadline|finalListDate|enrollmentDeadline|teachingStartsOn\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("dd.mm.yyyy")))
                // and the native control is gone, or the format would follow the browser again
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("type=\"date\""))));
    }

    private Call call(Long id, String year, String status) {
        Call c = new Call();
        c.setId(id);
        c.setAcademicYear(year);
        c.setName("Конкурс " + year);
        c.setStatus(status);
        return c;
    }
}
