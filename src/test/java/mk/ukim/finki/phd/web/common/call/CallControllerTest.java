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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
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
                        .param("appealDecisionDeadline", "05.06.2030")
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

    // ---- TX.6: the рокови, editable while the конкурс is a draft -----------------

    private Call scheduled(String status) {
        Call c = call(1L, "2030/2031", status);
        c.setOrganizerUnit("ФИНКИ, УКИМ");
        c.setTeachingStartsOn(LocalDate.of(2030, 10, 1));
        // midday UTC, so the rendered date is the same wherever the build runs
        c.setSubmissionDeadline(java.time.Instant.parse("2030-04-30T12:00:00Z"));
        c.setPreliminaryListDate(java.time.Instant.parse("2030-05-15T12:00:00Z"));
        c.setAppealDeadline(java.time.Instant.parse("2030-05-25T12:00:00Z"));
        c.setFinalListDate(java.time.Instant.parse("2030-06-10T12:00:00Z"));
        c.setEnrollmentDeadline(java.time.Instant.parse("2030-09-15T12:00:00Z"));
        given(calls.call(1L)).willReturn(c);
        given(calls.programmesOf(1L)).willReturn(List.of());
        given(studyPrograms.findAll()).willReturn(List.of());
        return c;
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void a_draft_shows_its_deadlines_in_a_form_filled_in_with_the_current_dates() throws Exception {
        scheduled("DRAFT");
        given(calls.nextStatus("DRAFT")).willReturn("PUBLISHED");

        String html = mvc.perform(get("/calls/1"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("action=\"/calls/1/schedule\"");
        // prefilled in the same dd.MM.yyyy the form posts back
        assertThat(html).containsPattern("name=\"submissionDeadline\" required\\s+value=\"30.04.2030\"");
        assertThat(html).containsPattern("name=\"enrollmentDeadline\" required\\s+value=\"15.09.2030\"");
        assertThat(html).containsPattern("name=\"teachingStartsOn\" required\\s+value=\"01.10.2030\"");
        assertThat(html).doesNotContain("роковите се дел од јавниот акт");
    }

    /** Art. 20(5), Art. 30: from publication the рокови are part of the public act. */
    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void a_published_call_shows_its_deadlines_but_offers_no_way_to_change_them() throws Exception {
        scheduled("PUBLISHED");
        given(calls.nextStatus("PUBLISHED")).willReturn("ACTIVE");

        String html = mvc.perform(get("/calls/1"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("<td>30.04.2030</td>", "<td>15.05.2030</td>", "<td>25.05.2030</td>",
                "<td>10.06.2030</td>", "<td>15.09.2030</td>", "<td>01.10.2030</td>");
        assertThat(html).contains("роковите се дел од јавниот акт");
        // the screen does not offer what V33 would refuse
        assertThat(html).doesNotContain("/calls/1/schedule", "name=\"submissionDeadline\"");
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void saving_the_deadlines_binds_dd_mm_yyyy_and_returns_to_the_deadlines() throws Exception {
        mvc.perform(post("/calls/1/schedule").with(csrf())
                        .param("teachingStartsOn", "01.10.2030")
                        .param("submissionDeadline", "30.04.2030")
                        .param("preliminaryListDate", "15.05.2030")
                        .param("appealDeadline", "25.05.2030")
                        .param("appealDecisionDeadline", "05.06.2030")
                        .param("finalListDate", "10.06.2030")
                        .param("enrollmentDeadline", "15.09.2030"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .redirectedUrl("/calls/1#schedule"))
                .andExpect(flash().attribute("noticeKey", "calls.scheduleSaved"));

        ArgumentCaptor<java.time.Instant> submission = ArgumentCaptor.forClass(java.time.Instant.class);
        then(calls).should().updateSchedule(org.mockito.ArgumentMatchers.eq(1L),
                org.mockito.ArgumentMatchers.eq(LocalDate.of(2030, 10, 1)),
                submission.capture(), any(), any(), any(), any(), any());
        // a рок entered as a date runs to the end of that day, local time — as on creation
        assertThat(submission.getValue().atZone(java.time.ZoneId.systemDefault()).toLocalDateTime())
                .isEqualTo(java.time.LocalDateTime.of(2030, 4, 30, 23, 59));
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void an_out_of_order_edit_gets_the_same_message_as_an_out_of_order_call() throws Exception {
        willThrow(new DataIntegrityViolationException(
                "ERROR: new row violates check constraint \"call_deadline_order_ck\""))
                .given(calls).updateSchedule(any(), any(), any(), any(), any(), any(), any(), any());

        mvc.perform(post("/calls/1/schedule").with(csrf())
                        .param("teachingStartsOn", "01.10.2030")
                        .param("submissionDeadline", "30.04.2030")
                        .param("preliminaryListDate", "25.05.2030")
                        .param("appealDeadline", "15.05.2030")
                        .param("appealDecisionDeadline", "05.06.2030")
                        .param("finalListDate", "10.06.2030")
                        .param("enrollmentDeadline", "15.09.2030"))
                .andExpect(flash().attribute("errorKey", "constraint.call_deadline_order_ck"));
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void an_edit_after_publication_says_why_it_was_refused() throws Exception {
        // a stale page, or a hand-made request: the form is not offered past DRAFT
        willThrow(new IllegalStateException("calls.error.scheduleNotDraft"))
                .given(calls).updateSchedule(any(), any(), any(), any(), any(), any(), any(), any());

        mvc.perform(post("/calls/1/schedule").with(csrf())
                        .param("teachingStartsOn", "01.10.2030")
                        .param("submissionDeadline", "30.04.2030")
                        .param("preliminaryListDate", "15.05.2030")
                        .param("appealDeadline", "25.05.2030")
                        .param("appealDecisionDeadline", "05.06.2030")
                        .param("finalListDate", "10.06.2030")
                        .param("enrollmentDeadline", "15.09.2030"))
                .andExpect(flash().attribute("errorKey", "calls.error.scheduleNotDraft"));

        scheduled("PUBLISHED");
        mvc.perform(get("/calls/1").flashAttr("errorKey", "calls.error.scheduleNotDraft"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "Роковите може да се менуваат само додека конкурсот е нацрт.")));
    }

    // ---- TX.20: the рок за одлучување по приговори (Art. 30) -------------------

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void a_draft_shows_and_edits_the_appeal_decision_deadline() throws Exception {
        Call c = scheduled("DRAFT");
        c.setAppealDecisionDeadline(java.time.Instant.parse("2030-06-05T12:00:00Z"));

        String html = mvc.perform(get("/calls/1")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("Рок за одлучување по приговори", "05.06.2030");
        assertThat(html).containsPattern("name=\"appealDecisionDeadline\" required\\s+value=\"05.06.2030\"");
        assertThat(html).doesNotContain("не е утврден посебно");
    }

    /** A конкурс from before V41 states none: the конечна листа is shown, and said to be the bound. */
    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void a_call_without_one_shows_the_final_list_date_as_the_bound() throws Exception {
        scheduled("PUBLISHED");

        mvc.perform(get("/calls/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("не е утврден посебно")));
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void an_appeal_decision_deadline_out_of_order_says_where_it_must_fall() throws Exception {
        willThrow(new DataIntegrityViolationException(
                "ERROR: new row violates check constraint \"call_appeal_decision_deadline_ck\""))
                .given(calls).updateSchedule(any(), any(), any(), any(), any(), any(), any(), any());

        mvc.perform(post("/calls/1/schedule").with(csrf())
                        .param("teachingStartsOn", "01.10.2030")
                        .param("submissionDeadline", "30.04.2030")
                        .param("preliminaryListDate", "15.05.2030")
                        .param("appealDeadline", "25.05.2030")
                        .param("appealDecisionDeadline", "20.06.2030")
                        .param("finalListDate", "10.06.2030")
                        .param("enrollmentDeadline", "15.09.2030"))
                .andExpect(flash().attribute("errorKey", "constraint.call_appeal_decision_deadline_ck"));
    }

    // ---- TX.19: the English version (Art. 20(1)) ------------------------------

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void a_draft_lists_what_still_has_no_english_version_before_it_can_be_published() throws Exception {
        scheduled("DRAFT");
        given(calls.nextStatus("DRAFT")).willReturn("PUBLISHED");
        given(calls.missingEnglish(1L)).willReturn(List.of(
                new CallService.MissingEnglish(null, "calls.selectionCriteria"),
                new CallService.MissingEnglish("INF", "calls.admissionConditions")));

        String html = mvc.perform(get("/calls/1"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("id=\"missing-english\"", "<li>Критериуми за селекција</li>",
                "<li>INF: Услови за запишување</li>");
        assertThat(html).contains("action=\"/calls/1/english\"", "name=\"selectionCriteriaEn\"");
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void a_fully_translated_draft_lists_nothing_and_a_published_call_offers_no_english_form() throws Exception {
        scheduled("DRAFT");
        given(calls.missingEnglish(1L)).willReturn(List.of());
        assertThat(mvc.perform(get("/calls/1")).andReturn().getResponse().getContentAsString())
                .doesNotContain("id=\"missing-english\"");

        scheduled("PUBLISHED");
        assertThat(mvc.perform(get("/calls/1")).andReturn().getResponse().getContentAsString())
                .doesNotContain("action=\"/calls/1/english\"", "id=\"missing-english\"");
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void saving_the_english_version_hands_every_field_to_the_service() throws Exception {
        mvc.perform(post("/calls/1/english").with(csrf())
                        .param("nameEn", "Call 2030/2031")
                        .param("organizerUnitEn", "FCSE")
                        .param("selectionCriteriaEn", "GPA 60%.")
                        .param("otherElementsEn", ""))
                .andExpect(redirectedUrl("/calls/1#english"))
                .andExpect(flash().attribute("noticeKey", "calls.detailsSaved"));

        then(calls).should().updateEnglishText(1L, "Call 2030/2031", "FCSE", "GPA 60%.", "");
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void publishing_without_the_english_version_says_so() throws Exception {
        willThrow(new IllegalStateException("calls.error.englishMissing"))
                .given(calls).advance(1L, "PUBLISHED", "koordinator");
        given(currentUser.requireUsername()).willReturn("koordinator");

        mvc.perform(post("/calls/1/advance").with(csrf()).param("toStatus", "PUBLISHED"))
                .andExpect(flash().attribute("errorKey", "calls.error.englishMissing"));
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
