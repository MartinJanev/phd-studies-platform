package mk.ukim.finki.phd.web.admission.review;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.service.admission.AdministrativeReviewService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(ReviewController.class)
@Import(SecurityConfig.class)
class ReviewControllerTest {

    @Autowired MockMvc mvc;

    @MockBean AdministrativeReviewService review;
    @MockBean CurrentUser currentUser;

    /** Every call carries the actor (V36, TX.22); a test that cares who it is overrides this. */
    @org.junit.jupiter.api.BeforeEach
    void actingAsTheOffice() {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.ADMIN_OFFICE));
        given(currentUser.requireUsername()).willReturn("sluzba");
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void an_application_or_document_of_another_programme_is_forbidden_not_shown() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.COORDINATOR));
        given(currentUser.requireUsername()).willReturn("koordinator");
        given(review.applicationDetail(eq(1L), any(), any()))
                .willThrow(new org.springframework.security.access.AccessDeniedException("other programme"));
        given(review.download(eq(9L), any(), any()))
                .willThrow(new org.springframework.security.access.AccessDeniedException("other programme"));

        mvc.perform(get("/review/applications/1")).andExpect(status().isForbidden());
        mvc.perform(get("/review/documents/9")).andExpect(status().isForbidden());

        mvc.perform(get("/review/queue")).andExpect(status().isOk());
        then(review).should().submittedApplications(ActorRole.COORDINATOR, "koordinator");
    }

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void queue_lists_submitted_applications() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.ADMIN_OFFICE));
        given(review.submittedApplications(any(), any())).willReturn(List.of(application()));

        mvc.perform(get("/review/queue"))
                .andExpect(status().isOk())
                .andExpect(view().name("review/queue"))
                .andExpect(model().attributeExists("applications"))
                // Art. 26(3): the служба is not among those who may know the шифра (RC.3).
                .andExpect(content().string(not(containsString("INF-0001"))))
                .andExpect(content().string(containsString("Ана Стојанова")))
                .andExpect(content().string(containsString("Информатика")))
                .andExpect(content().string(containsString("/review/applications/1")));
    }

    @Test
    void anonymous_users_are_redirected_to_login() throws Exception {
        mvc.perform(get("/review/queue"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void detail_shows_candidate_prior_education_and_document_checklist() throws Exception {
        given(review.applicationDetail(eq(1L), any(), any())).willReturn(application());
        given(review.priorEducation(eq(1L), any(), any())).willReturn(List.of());
        given(review.requiredDocuments(eq(1L), any(), any())).willReturn(List.of(
                new AdministrativeReviewService.DocumentStatus("CV", true, false, 9L, "CV.pdf")));

        mvc.perform(get("/review/applications/1"))
                .andExpect(status().isOk())
                .andExpect(view().name("review/detail"))
                .andExpect(content().string(containsString("Ана")))
                .andExpect(content().string(containsString("Стојанова")))
                .andExpect(content().string(containsString("ana@example.mk")));
    }

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void to_academic_calls_the_service_with_the_current_user_and_redirects_to_the_queue() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.ADMIN_OFFICE));
        given(currentUser.requireUsername()).willReturn("sluzba");

        // The application has left this reviewer's queue once decided, so a successful
        // decision sends them back to it rather than stranding them on the detail page.
        mvc.perform(post("/review/applications/1/to-academic").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/review/queue"))
                .andExpect(flash().attribute("noticeKey", "review.detail.toAcademicOk"));

        then(review).should().passToAcademicReview(1L, ActorRole.ADMIN_OFFICE, "sluzba");
    }

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void to_academic_flashes_an_error_key_and_stays_on_detail_when_the_guard_refuses() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.ADMIN_OFFICE));
        given(currentUser.requireUsername()).willReturn("sluzba");
        willThrow(new TransitionNotAllowedException("not allowed", null))
                .given(review).passToAcademicReview(anyLong(), any(), any());

        // Nothing changed, so stay on the detail page rather than send them to a queue
        // that still (correctly) shows this application.
        mvc.perform(post("/review/applications/1/to-academic").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/review/applications/1"))
                .andExpect(flash().attribute("errorKey", "review.error.transition"));
    }

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void reject_requires_a_note_and_flashes_an_error_key_and_stays_on_detail_when_missing() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.ADMIN_OFFICE));
        given(currentUser.requireUsername()).willReturn("sluzba");
        willThrow(new IllegalArgumentException("incomplete-documents rejection requires a note"))
                .given(review).rejectIncompleteDocuments(eq(1L), any(), any(), eq(" "));

        mvc.perform(post("/review/applications/1/reject").param("note", " ").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/review/applications/1"))
                .andExpect(flash().attribute("errorKey", "review.error.reasonRequired"));
    }

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void reject_passes_the_note_through_and_redirects_to_the_queue() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.ADMIN_OFFICE));
        given(currentUser.requireUsername()).willReturn("sluzba");

        mvc.perform(post("/review/applications/1/reject").param("note", "недостасува CV").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/review/queue"))
                .andExpect(flash().attribute("noticeKey", "review.detail.rejectOk"));

        then(review).should().rejectIncompleteDocuments(1L, ActorRole.ADMIN_OFFICE, "sluzba", "недостасува CV");
    }

    private static Application application() {
        StudyProgram sp = new StudyProgram();
        sp.setCode("INF");
        sp.setName("Информатика");
        sp.setNameEn("Informatics");

        Call call = new Call();
        call.setAcademicYear("2026/2027");

        CallStudyProgram csp = new CallStudyProgram();
        csp.setStudyProgram(sp);
        csp.setCall(call);

        Candidate candidate = new Candidate();
        candidate.setFirstName("Ана");
        candidate.setLastName("Стојанова");
        candidate.setEmail("ana@example.mk");
        candidate.setDateOfBirth(LocalDate.of(1998, 4, 12));
        candidate.setCitizenship("MK");
        candidate.setIdentityDocumentType("NATIONAL_ID");
        candidate.setIdentityDocumentNumber("1204998455012");

        Application app = new Application();
        app.setId(1L);
        app.setApplicationCode("INF-0001");
        app.setCallStudyProgram(csp);
        app.setCandidate(candidate);
        app.setStatus("SUBMITTED");
        app.setSubmittedAt(Instant.parse("2026-04-20T08:00:00Z"));
        return app;
    }

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void an_attached_document_is_a_link_to_the_file() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.ADMIN_OFFICE));
        given(review.applicationDetail(eq(1L), any(), any())).willReturn(application());
        given(review.priorEducation(eq(1L), any(), any())).willReturn(List.of());
        given(review.requiredDocuments(eq(1L), any(), any())).willReturn(List.of(
                new AdministrativeReviewService.DocumentStatus("CV", true, true, 9L, "biografija.pdf"),
                new AdministrativeReviewService.DocumentStatus("DIPLOMA", true, false, null, null)));

        mvc.perform(get("/review/applications/1"))
                .andExpect(status().isOk())
                // Art. 25 makes checking them this gate's job, so it must be able to open them
                .andExpect(content().string(containsString("/review/documents/9")))
                .andExpect(content().string(containsString("biografija.pdf")))
                // and passing the case on asks first
                .andExpect(content().string(containsString("onsubmit")));
    }

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void the_reviewer_can_open_a_document_without_owning_it() throws Exception {
        // The candidate's own endpoint refuses anyone but the owner, so the gate needs its own.
        given(review.download(eq(9L), any(), any())).willReturn(new AdministrativeReviewService.Download(
                "biografija.pdf", "application/pdf",
                new java.io.ByteArrayInputStream("hello".getBytes())));

        mvc.perform(get("/review/documents/9"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("biografija.pdf")));
    }

    @Test
    void an_anonymous_user_cannot_read_a_candidates_documents() throws Exception {
        mvc.perform(get("/review/documents/9"))
                .andExpect(status().is3xxRedirection());
    }
}
