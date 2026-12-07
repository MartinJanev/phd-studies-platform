package mk.ukim.finki.phd.web.admission.candidate;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.admission.ApplicationDocument;
import mk.ukim.finki.phd.model.admission.PriorEducation;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.CallStudyProgramMentor;
import mk.ukim.finki.phd.model.common.DocumentType;
import mk.ukim.finki.phd.model.common.Mentor;
import mk.ukim.finki.phd.model.common.Professor;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.model.exceptions.DuplicateApplicationException;
import mk.ukim.finki.phd.model.exceptions.MissingDocumentsException;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import mk.ukim.finki.phd.repository.common.DocumentTypeRepository;
import mk.ukim.finki.phd.service.admission.CandidateApplicationService;
import mk.ukim.finki.phd.service.admission.CandidateApplicationService.Download;
import mk.ukim.finki.phd.service.admission.CandidateApplicationService.RequiredDocumentStatus;
import mk.ukim.finki.phd.service.admission.CandidateApplicationService.StatusStep;
import mk.ukim.finki.phd.service.common.CallService;
import mk.ukim.finki.phd.service.common.CurrentUser;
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

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.stringContainsInOrder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * The candidate's own applications, rendered through the real templates and the real message
 * bundle, with the real {@link ErrorKeys} so a refusal maps to the key a candidate would see.
 *
 * <p>Two things run through every test here. The acting user is always {@code "ana"} because
 * {@link CurrentUser} says so, never because the request does. And what the candidate may
 * still change depends on one thing only — whether the application is still a draft.
 */
@WebMvcTest(CandidateApplicationController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
@WithMockUser(username = "ana", roles = "CANDIDATE")
class CandidateApplicationControllerTest {

    @Autowired MockMvc mvc;

    @MockBean CurrentUser currentUser;
    @MockBean CandidateApplicationService service;
    @MockBean CallService calls;
    @MockBean DocumentTypeRepository documentTypes;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("ana");
    }

    // ---- the list -------------------------------------------------------------

    @Test
    void lists_my_applications_with_the_act_each_status_still_allows() throws Exception {
        given(service.myApplications("ana")).willReturn(List.of(
                application(1L, "DRAFT"),
                application(2L, "SUBMITTED"),
                application(3L, "PRELIMINARY_REJECTED"),
                application(4L, "APPEAL_SUBMITTED")));

        String html = mvc.perform(get("/my/applications"))
                .andExpect(status().isOk())
                .andExpect(view().name("candidate/applications"))
                .andReturn().getResponse().getContentAsString();

        // a draft has no шифра yet; everything after it does
        assertThat(html).contains("(нацрт)", "INF-2026-00002", "Информатика", "<td>Поднесена</td>");
        // only a draft can be deleted — after submission it is part of the конкурс
        assertThat(html).contains("/my/applications/1/delete");
        assertThat(html).doesNotContain("/my/applications/2/delete", "/my/applications/3/delete");
        // Art. 28: the приговор is offered where there is something to appeal, and stays
        // reachable (as "filed") once it has been lodged
        assertThat(html).contains("/my/applications/3/appeal", "/my/applications/4/appeal");
        assertThat(html).doesNotContain("/my/applications/1/appeal", "/my/applications/2/appeal");
        assertThat(html).contains("btn small appeal filed");
    }

    @Test
    void offers_only_the_open_programmes_and_preselects_the_one_chosen_on_the_public_screen() throws Exception {
        given(service.myApplications("ana")).willReturn(List.of());
        given(calls.openProgrammes()).willReturn(List.of(programme(5L, "Информатика"), programme(6L, "Биоинформатика")));

        String html = mvc.perform(get("/my/applications").param("programme", "6"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("Сè уште немате поднесено пријава.");
        assertThat(html).contains("<option value=\"5\">Информатика — 2026/2027</option>");
        assertThat(html).containsPattern(
                "<option value=\"6\"\\s+selected=\"selected\">Биоинформатика — 2026/2027</option>");
    }

    @Test
    void says_so_when_no_call_is_open_instead_of_showing_an_empty_form() throws Exception {
        given(service.myApplications("ana")).willReturn(List.of());
        given(calls.openProgrammes()).willReturn(List.of());

        mvc.perform(get("/my/applications"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Во моментов нема конкурс отворен за пријавување.")))
                .andExpect(content().string(not(containsString("name=\"callStudyProgramId\""))));
    }

    // ---- creating a draft -----------------------------------------------------

    @Test
    void creating_a_draft_lands_on_it() throws Exception {
        given(service.createDraft("ana", 5L, "Машинско учење")).willReturn(application(7L, "DRAFT"));

        mvc.perform(post("/my/applications").with(csrf())
                        .param("callStudyProgramId", "5")
                        .param("researchInterest", "Машинско учење"))
                .andExpect(redirectedUrl("/my/applications/7"));
    }

    @Test
    void a_second_application_for_the_same_programme_is_refused_in_words() throws Exception {
        given(service.createDraft(eq("ana"), eq(5L), any())).willThrow(new DuplicateApplicationException());

        mvc.perform(post("/my/applications").with(csrf()).param("callStudyProgramId", "5"))
                .andExpect(redirectedUrl("/my/applications"))
                .andExpect(flash().attribute("errorKey", "my.applications.duplicate"));

        given(service.myApplications("ana")).willReturn(List.of());
        mvc.perform(get("/my/applications").flashAttr("errorKey", "my.applications.duplicate"))
                .andExpect(content().string(containsString("Веќе имате пријава за оваа студиска програма.")));
    }

    // ---- the detail: a draft is editable, anything later is not ---------------

    @Test
    void a_draft_offers_everything_the_candidate_can_still_change() throws Exception {
        detail("DRAFT");

        String html = mvc.perform(get("/my/applications/1"))
                .andExpect(status().isOk())
                .andExpect(view().name("candidate/application-detail"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("<h1>(нацрт)</h1>", "<strong>Нацрт</strong>");
        assertThat(html).contains(
                "action=\"/my/applications/1/documents\"",
                "action=\"/my/applications/1/documents/31/delete\"",
                "action=\"/my/applications/1/prior-education\"",
                "action=\"/my/applications/1/prior-education/21\"",
                "action=\"/my/applications/1/prior-education/21/delete\"",
                "action=\"/my/applications/1/mentor\"",
                "action=\"/my/applications/1/submit\"",
                "action=\"/my/applications/1/delete\"");
        // the edit dialog comes back filled in, dates in the dd.MM.yyyy the form posts
        assertThat(html).contains("id=\"pe-edit-21\"", "value=\"01.07.2020\"");
        assertThat(html).doesNotContain("<select id=\"mentorId\" name=\"mentorId\" disabled");
    }

    /**
     * After submission the prior studies are what U1 and U2 were computed from (Art. 21) and
     * the documents are what the служба checked — the page shows them and offers no way in.
     */
    @Test
    void a_submitted_application_is_shown_but_no_longer_editable() throws Exception {
        detail("SUBMITTED");

        String html = mvc.perform(get("/my/applications/1"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("<h1>INF-2026-00001</h1>", "<strong>Поднесена</strong>");
        // still readable …
        assertThat(html).contains("ФИНКИ", "8.50", "cv.pdf", "href=\"/my/documents/31\"");
        // … but every form that changes it is gone
        assertThat(html).doesNotContain(
                "action=\"/my/applications/1/documents\"",
                "/documents/31/delete",
                "action=\"/my/applications/1/prior-education",
                "id=\"pe-edit-21\"",
                "action=\"/my/applications/1/submit\"",
                "action=\"/my/applications/1/delete\"");
        // the proposed mentor stays visible, as a disabled choice with no save button
        assertThat(html).contains("disabled=\"disabled\"");
        assertThat(html).doesNotContain("Зачувај ментор");
    }

    @Test
    void the_document_checklist_marks_what_is_mandatory_and_what_is_attached() throws Exception {
        detail("DRAFT");

        mvc.perform(get("/my/applications/1"))
                .andExpect(status().isOk())
                // CV: mandatory and attached; diploma: mandatory and missing; other: optional
                .andExpect(content().string(stringContainsInOrder(
                        "<span>Биографија (CV)</span>", "class=\"req\"", "class=\"ok\">Приложен",
                        "<span>Дипломи/уверенија</span>", "class=\"req\"", "class=\"missing\">Недостасува",
                        "<span>Друг документ</span>", "class=\"missing\">Недостасува")))
                // the uploaded file, with its size in KB
                .andExpect(content().string(stringContainsInOrder("cv.pdf", "12 KB")));
    }

    @Test
    void the_mentor_dropdown_offers_the_accredited_mentors_and_selects_the_proposed_one() throws Exception {
        detail("DRAFT");

        String html = mvc.perform(get("/my/applications/1"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("<option value=\"41\">проф. д-р Иван Петров</option>");
        assertThat(html).containsPattern(
                "<option value=\"42\"\\s+selected=\"selected\">доц. д-р Марија Илиева</option>");
    }

    @Test
    void says_so_when_the_programme_has_no_accredited_mentor_yet() throws Exception {
        detail("DRAFT");
        given(service.availableMentors(1L, "ana")).willReturn(List.of());

        mvc.perform(get("/my/applications/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(
                        "За оваа студиска програма сè уште нема акредитирани ментори.")))
                .andExpect(content().string(not(containsString("name=\"mentorId\""))));
    }

    @Test
    void an_empty_draft_says_what_is_missing_instead_of_showing_empty_tables() throws Exception {
        given(service.myApplication(1L, "ana")).willReturn(application(1L, "DRAFT"));

        mvc.perform(get("/my/applications/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Не е внесено претходно образование.")))
                .andExpect(content().string(containsString("Овој конкурс не бара документи.")))
                .andExpect(content().string(containsString("Сè уште нема прикачени документи.")));
    }

    @Test
    void the_appeal_is_reachable_from_a_rejected_application_and_from_no_other() throws Exception {
        detail("INELIGIBLE");
        mvc.perform(get("/my/applications/1"))
                .andExpect(content().string(containsString("href=\"/my/applications/1/appeal\"")));

        detail("SUBMITTED");
        mvc.perform(get("/my/applications/1"))
                .andExpect(content().string(not(containsString("/my/applications/1/appeal"))));
    }

    // ---- TX.4: the status history timeline ------------------------------------

    @Test
    void shows_every_step_in_order_with_date_actor_and_reason() throws Exception {
        detail("INELIGIBLE");
        // Midday UTC, so the rendered date is the same in any time zone the build runs in.
        given(service.statusHistory(1L, "ana")).willReturn(List.of(
                new StatusStep("DRAFT", "SUBMITTED", "CANDIDATE", null,
                        Instant.parse("2027-01-10T12:00:00Z")),
                new StatusStep("SUBMITTED", "UNDER_ADMINISTRATIVE_REVIEW", "ADMIN_OFFICE", null,
                        Instant.parse("2027-01-12T12:00:00Z")),
                new StatusStep("UNDER_ADMINISTRATIVE_REVIEW", "INELIGIBLE", "ADMIN_OFFICE",
                        "INCOMPLETE_DOCUMENTS", Instant.parse("2027-01-15T12:00:00Z"))));

        mvc.perform(get("/my/applications/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Историја на статусот")))
                .andExpect(content().string(stringContainsInOrder(
                        "class=\"timeline\"",
                        "Поднесена", "10.01.2027", "Кандидат",
                        "Административна проверка", "12.01.2027", "Служба",
                        "Не ги исполнува условите", "15.01.2027",
                        "некомплетна документација")));
    }

    @Test
    void a_draft_shows_no_timeline_because_nothing_has_happened_yet() throws Exception {
        detail("DRAFT");
        given(service.statusHistory(1L, "ana")).willReturn(List.of());

        mvc.perform(get("/my/applications/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Историја на статусот"))))
                .andExpect(content().string(not(containsString("class=\"timeline\""))));
    }

    // ---- submitting -----------------------------------------------------------

    @Test
    void submitting_announces_it_at_the_top_of_the_page() throws Exception {
        mvc.perform(post("/my/applications/1/submit").with(csrf()))
                .andExpect(redirectedUrl("/my/applications/1"))
                .andExpect(flash().attribute("submitted", true));
        then(service).should().submit(1L, "ana");

        detail("SUBMITTED");
        mvc.perform(get("/my/applications/1").flashAttr("submitted", true))
                .andExpect(content().string(containsString("Пријавата е успешно поднесена.")));
    }

    /** The candidate reads "Биографија (CV)", not the database's "CV, DIPLOMA". */
    @Test
    void missing_documents_are_named_in_the_candidates_own_language() throws Exception {
        willThrow(new MissingDocumentsException(List.of("CV", "DIPLOMA"))).given(service).submit(1L, "ana");

        mvc.perform(post("/my/applications/1/submit").with(csrf()))
                .andExpect(redirectedUrl("/my/applications/1"))
                .andExpect(flash().attribute("missingDocuments", List.of("CV", "DIPLOMA")))
                .andExpect(flash().attributeCount(1));

        detail("DRAFT");
        mvc.perform(get("/my/applications/1").flashAttr("missingDocuments", List.of("CV", "DIPLOMA")))
                .andExpect(content().string(stringContainsInOrder(
                        "Недостасуваат задолжителните документи:", "Биографија (CV), ", "Дипломи/уверенија")));
    }

    @Test
    void a_submission_the_database_refuses_is_reported_without_the_databases_text() throws Exception {
        willThrow(new TransitionNotAllowedException("ERROR: submission window closed", null))
                .given(service).submit(1L, "ana");

        mvc.perform(post("/my/applications/1/submit").with(csrf()))
                .andExpect(redirectedUrl("/my/applications/1"))
                .andExpect(flash().attribute("errorKey", "candidate.error.submit"));

        detail("DRAFT");
        mvc.perform(get("/my/applications/1").flashAttr("errorKey", "candidate.error.submit"))
                .andExpect(content().string(containsString("Пријавата не може да се поднесе.")));
    }

    @Test
    void submitting_what_is_no_longer_a_draft_is_reported_not_thrown() throws Exception {
        willThrow(new IllegalStateException("the application is no longer a draft (SUBMITTED)"))
                .given(service).submit(1L, "ana");

        mvc.perform(post("/my/applications/1/submit").with(csrf()))
                .andExpect(flash().attribute("errorKey", "candidate.error.submit"));
    }

    // ---- deleting a draft -----------------------------------------------------

    @Test
    void deleting_a_draft_returns_to_the_list() throws Exception {
        mvc.perform(post("/my/applications/1/delete").with(csrf()))
                .andExpect(redirectedUrl("/my/applications"))
                .andExpect(flash().attribute("noticeKey", "candidate.notice.draftDeleted"));

        then(service).should().deleteDraft(1L, "ana");
    }

    @Test
    void a_delete_that_is_refused_stays_on_the_application() throws Exception {
        willThrow(new IllegalStateException("the application is no longer a draft (SUBMITTED)"))
                .given(service).deleteDraft(1L, "ana");

        mvc.perform(post("/my/applications/1/delete").with(csrf()))
                .andExpect(redirectedUrl("/my/applications/1"))
                .andExpect(flash().attribute("errorKey", "candidate.error.deleteDraft"));
    }

    // ---- proposed mentor ------------------------------------------------------

    @Test
    void proposing_a_mentor_returns_to_the_mentor_section() throws Exception {
        mvc.perform(post("/my/applications/1/mentor").with(csrf()).param("mentorId", "42"))
                .andExpect(redirectedUrl("/my/applications/1#mentor"))
                .andExpect(flash().attribute("noticeKey", "candidate.notice.mentorSaved"));

        then(service).should().proposeMentor(1L, "ana", 42L);
    }

    @Test
    void choosing_no_mentor_clears_the_proposal() throws Exception {
        // the "— без предложен ментор —" option posts an empty value
        mvc.perform(post("/my/applications/1/mentor").with(csrf()).param("mentorId", ""))
                .andExpect(redirectedUrl("/my/applications/1#mentor"));

        then(service).should().proposeMentor(1L, "ana", null);
    }

    @Test
    void a_mentor_who_is_not_accredited_for_the_programme_is_refused() throws Exception {
        willThrow(new IllegalArgumentException("that mentor is not accredited for this study programme"))
                .given(service).proposeMentor(1L, "ana", 99L);

        mvc.perform(post("/my/applications/1/mentor").with(csrf()).param("mentorId", "99"))
                .andExpect(redirectedUrl("/my/applications/1#mentor"))
                .andExpect(flash().attribute("errorKey", "candidate.error.mentor"));
    }

    // ---- documents ------------------------------------------------------------

    @Test
    void uploading_a_document_returns_to_the_documents_section() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "cv.pdf", "application/pdf", new byte[]{1, 2, 3});

        mvc.perform(multipart("/my/applications/1/documents").file(file).with(csrf())
                        .param("documentTypeCode", "CV"))
                .andExpect(redirectedUrl("/my/applications/1#documents"))
                .andExpect(flash().attribute("noticeKey", "candidate.notice.documentUploaded"));

        then(service).should().uploadDocument(1L, "ana", "CV", file);
    }

    /** A disallowed format is refused by the database (FK to allowed_document_format). */
    @Test
    void an_upload_the_database_refuses_is_reported_not_thrown() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "cv.exe", "application/x-msdownload", new byte[]{1});
        willThrow(new IllegalStateException("ERROR: insert violates foreign key ..."))
                .given(service).uploadDocument(anyLong(), anyString(), anyString(), any());

        mvc.perform(multipart("/my/applications/1/documents").file(file).with(csrf())
                        .param("documentTypeCode", "CV"))
                .andExpect(redirectedUrl("/my/applications/1#documents"))
                .andExpect(flash().attribute("errorKey", "candidate.error.upload"));
    }

    @Test
    void deleting_a_document_returns_to_the_documents_section() throws Exception {
        mvc.perform(post("/my/applications/1/documents/31/delete").with(csrf()))
                .andExpect(redirectedUrl("/my/applications/1#documents"))
                .andExpect(flash().attribute("noticeKey", "candidate.notice.documentDeleted"));

        then(service).should().deleteDocument(31L, "ana");
    }

    @Test
    void a_document_delete_that_is_refused_is_reported_not_thrown() throws Exception {
        willThrow(new IllegalStateException("the application is no longer a draft (SUBMITTED)"))
                .given(service).deleteDocument(31L, "ana");

        mvc.perform(post("/my/applications/1/documents/31/delete").with(csrf()))
                .andExpect(redirectedUrl("/my/applications/1#documents"))
                .andExpect(flash().attribute("errorKey", "candidate.error.deleteDocument"));
    }

    @Test
    void downloading_streams_the_file_back_under_its_own_name_and_type() throws Exception {
        byte[] bytes = "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);
        given(service.download(31L, "ana"))
                .willReturn(new Download("cv.pdf", "application/pdf", new ByteArrayInputStream(bytes)));

        mvc.perform(get("/my/documents/31"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"cv.pdf\""))
                .andExpect(content().contentType("application/pdf"))
                .andExpect(content().bytes(bytes));
    }

    // ---- prior education ------------------------------------------------------

    @Test
    void adding_a_prior_study_parses_the_form_and_returns_to_the_add_form() throws Exception {
        mvc.perform(post("/my/applications/1/prior-education").with(csrf())
                        .param("kind", "FIRST_CYCLE")
                        .param("institution", "ФИНКИ")
                        .param("programName", "Информатика")
                        .param("ects", "180")
                        .param("gpa", "8.50")
                        .param("taughtInEnglish", "true")
                        .param("completedOn", "01.07.2020"))
                // back to the add form, so several can be entered in a row
                .andExpect(redirectedUrl("/my/applications/1#prior-education"))
                .andExpect(flash().attributeCount(0));

        then(service).should().addPriorEducation(1L, "ana", "FIRST_CYCLE", "ФИНКИ", "Информатика",
                new BigDecimal("180"), new BigDecimal("8.50"), true, LocalDate.of(2020, 7, 1));
    }

    @Test
    void an_unticked_taught_in_english_box_means_no() throws Exception {
        // an unchecked checkbox posts nothing at all
        mvc.perform(post("/my/applications/1/prior-education").with(csrf())
                        .param("kind", "SECOND_CYCLE")
                        .param("institution", "ФИНКИ")
                        .param("programName", "СИИС")
                        .param("ects", "120")
                        .param("gpa", "9.00")
                        .param("completedOn", "01.07.2022"))
                .andExpect(redirectedUrl("/my/applications/1#prior-education"));

        then(service).should().addPriorEducation(1L, "ana", "SECOND_CYCLE", "ФИНКИ", "СИИС",
                new BigDecimal("120"), new BigDecimal("9.00"), false, LocalDate.of(2022, 7, 1));
    }

    /** e.g. the same cycle declared twice, or a GPA outside 5–10 — the database rejects it. */
    @Test
    void a_prior_study_the_database_refuses_is_reported_not_thrown() throws Exception {
        willThrow(new IllegalStateException("ERROR: new row violates check ..."))
                .given(service).addPriorEducation(anyLong(), anyString(), anyString(), anyString(),
                        anyString(), any(), any(), anyBoolean(), any());

        mvc.perform(post("/my/applications/1/prior-education").with(csrf())
                        .param("kind", "FIRST_CYCLE")
                        .param("institution", "ФИНКИ")
                        .param("programName", "Информатика")
                        .param("ects", "180")
                        .param("gpa", "11")
                        .param("completedOn", "01.07.2020"))
                .andExpect(redirectedUrl("/my/applications/1#prior-education"))
                .andExpect(flash().attribute("errorKey", "candidate.error.priorEducation"));
    }

    /**
     * The form posts dd.MM.yyyy. Spring also accepts an ISO date as a fallback, so the one
     * thing that must not happen is a date it cannot read being saved as something else.
     */
    @Test
    void a_date_that_cannot_be_read_is_a_bad_request_and_saves_nothing() throws Exception {
        mvc.perform(post("/my/applications/1/prior-education").with(csrf())
                        .param("kind", "FIRST_CYCLE")
                        .param("institution", "ФИНКИ")
                        .param("programName", "Информатика")
                        .param("ects", "180")
                        .param("gpa", "8.50")
                        .param("completedOn", "07/01/2020"))
                .andExpect(status().isBadRequest());

        then(service).shouldHaveNoInteractions();
    }

    @Test
    void editing_a_prior_study_returns_to_the_table_it_is_in() throws Exception {
        mvc.perform(post("/my/applications/1/prior-education/21").with(csrf())
                        .param("kind", "FIRST_CYCLE")
                        .param("institution", "ПМФ")
                        .param("programName", "Математика")
                        .param("ects", "240")
                        .param("gpa", "9.10")
                        .param("completedOn", "15.09.2019"))
                .andExpect(redirectedUrl("/my/applications/1#prior-education-list"));

        then(service).should().updatePriorEducation(1L, "ana", 21L, "FIRST_CYCLE", "ПМФ", "Математика",
                new BigDecimal("240"), new BigDecimal("9.10"), false, LocalDate.of(2019, 9, 15));
    }

    @Test
    void an_edit_that_is_refused_is_reported_not_thrown() throws Exception {
        willThrow(new IllegalStateException("the application is no longer a draft (SUBMITTED)"))
                .given(service).updatePriorEducation(anyLong(), anyString(), anyLong(), anyString(),
                        anyString(), anyString(), any(), any(), anyBoolean(), any());

        mvc.perform(post("/my/applications/1/prior-education/21").with(csrf())
                        .param("kind", "FIRST_CYCLE")
                        .param("institution", "ПМФ")
                        .param("programName", "Математика")
                        .param("ects", "240")
                        .param("gpa", "9.10")
                        .param("completedOn", "15.09.2019"))
                .andExpect(redirectedUrl("/my/applications/1#prior-education-list"))
                .andExpect(flash().attribute("errorKey", "candidate.error.priorEducation"));
    }

    @Test
    void deleting_a_prior_study_returns_to_the_table() throws Exception {
        mvc.perform(post("/my/applications/1/prior-education/21/delete").with(csrf()))
                .andExpect(redirectedUrl("/my/applications/1#prior-education-list"))
                .andExpect(flash().attributeCount(0));

        then(service).should().deletePriorEducation(1L, "ana", 21L);
    }

    @Test
    void a_prior_study_delete_that_is_refused_is_reported_not_thrown() throws Exception {
        willThrow(new IllegalArgumentException("no prior education 21 on application 1"))
                .given(service).deletePriorEducation(1L, "ana", 21L);

        mvc.perform(post("/my/applications/1/prior-education/21/delete").with(csrf()))
                .andExpect(redirectedUrl("/my/applications/1#prior-education-list"))
                .andExpect(flash().attribute("errorKey", "candidate.error.deletePriorEducation"));
    }

    /** Every key the controller can flash has to exist, or the page dies on the redirect. */
    @Test
    void every_flashed_message_renders_on_the_detail_screen() throws Exception {
        detail("DRAFT");

        for (String key : List.of("candidate.notice.mentorSaved", "candidate.notice.documentUploaded",
                "candidate.notice.documentDeleted")) {
            mvc.perform(get("/my/applications/1").flashAttr("noticeKey", key))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("class=\"notice\"")));
        }
        for (String key : List.of("candidate.error.mentor", "candidate.error.deleteDraft",
                "candidate.error.upload", "candidate.error.deleteDocument",
                "candidate.error.priorEducation", "candidate.error.deletePriorEducation")) {
            mvc.perform(get("/my/applications/1").flashAttr("errorKey", key))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("class=\"error\"")))
                    // a key missing from the bundle renders as ??key_mk??
                    .andExpect(content().string(not(containsString("??"))));
        }
    }

    // ---- the outer gate -------------------------------------------------------

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void staff_cannot_reach_the_candidates_own_screens() throws Exception {
        mvc.perform(get("/my/applications")).andExpect(status().isForbidden());
        mvc.perform(get("/my/applications/1")).andExpect(status().isForbidden());
        mvc.perform(get("/my/documents/31")).andExpect(status().isForbidden());
        mvc.perform(post("/my/applications/1/submit").with(csrf())).andExpect(status().isForbidden());

        then(service).shouldHaveNoInteractions();
    }

    @Test
    void a_post_without_the_csrf_token_is_refused() throws Exception {
        mvc.perform(post("/my/applications/1/submit")).andExpect(status().isForbidden());
        mvc.perform(post("/my/applications/1/delete")).andExpect(status().isForbidden());

        then(service).shouldHaveNoInteractions();
    }

    // ---- fixtures -------------------------------------------------------------

    private static CallStudyProgram programme(Long id, String name) {
        StudyProgram sp = new StudyProgram();
        sp.setCode("INF");
        sp.setName(name);

        Call call = new Call();
        call.setAcademicYear("2026/2027");

        CallStudyProgram csp = new CallStudyProgram();
        csp.setId(id);
        csp.setCall(call);
        csp.setStudyProgram(sp);
        return csp;
    }

    /** A draft has no шифра; anything later carries one (the V1 "submitted shape"). */
    private static Application application(Long id, String status) {
        Application a = new Application();
        a.setId(id);
        a.setApplicationCode("DRAFT".equals(status) ? null : "INF-2026-0000" + id);
        a.setStatus(status);
        a.setCallStudyProgram(programme(5L, "Информатика"));
        return a;
    }

    /** Application 1 with one prior study, one uploaded CV, a checklist and two mentors. */
    private void detail(String status) {
        Application a = application(1L, status);
        a.setProposedMentorId(42L);
        given(service.myApplication(1L, "ana")).willReturn(a);

        PriorEducation pe = new PriorEducation();
        pe.setId(21L);
        pe.setKind("FIRST_CYCLE");
        pe.setInstitution("ФИНКИ");
        pe.setProgramName("Информатика");
        pe.setEcts(new BigDecimal("180"));
        pe.setGpa(new BigDecimal("8.50"));
        pe.setTaughtInEnglish(false);
        pe.setCompletedOn(LocalDate.of(2020, 7, 1));
        given(service.priorEducation(1L, "ana")).willReturn(List.of(pe));

        ApplicationDocument cv = new ApplicationDocument();
        cv.setId(31L);
        cv.setDocumentTypeCode("CV");
        cv.setFileName("cv.pdf");
        cv.setContentType("application/pdf");
        cv.setSizeBytes(12L * 1024);
        given(service.documents(1L, "ana")).willReturn(List.of(cv));

        given(service.requiredDocuments(1L, "ana")).willReturn(List.of(
                new RequiredDocumentStatus("CV", true, true),
                new RequiredDocumentStatus("DIPLOMA", true, false),
                new RequiredDocumentStatus("OTHER", false, false)));
        given(documentTypes.findAllByOrderBySortOrderAsc()).willReturn(
                List.of(documentType("CV"), documentType("DIPLOMA"), documentType("OTHER")));

        given(service.availableMentors(1L, "ana")).willReturn(List.of(
                mentor(41L, "проф. д-р", "Иван", "Петров"),
                mentor(42L, "доц. д-р", "Марија", "Илиева")));
    }

    private static DocumentType documentType(String code) {
        DocumentType t = new DocumentType();
        t.setCode(code);
        return t;
    }

    private static CallStudyProgramMentor mentor(Long id, String title, String first, String last) {
        Professor p = new Professor();
        p.setTitle(title);
        p.setFirstName(first);
        p.setLastName(last);

        Mentor m = new Mentor();
        m.setId(id);
        m.setProfessor(p);

        CallStudyProgramMentor accredited = new CallStudyProgramMentor();
        accredited.setMentorId(id);
        accredited.setMentor(m);
        return accredited;
    }
}
