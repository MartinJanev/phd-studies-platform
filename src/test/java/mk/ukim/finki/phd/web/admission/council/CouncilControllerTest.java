package mk.ukim.finki.phd.web.admission.council;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.enumerations.ConditionCode;
import mk.ukim.finki.phd.eligibility.ConditionResult;
import mk.ukim.finki.phd.eligibility.EligibilityEvaluation;
import mk.ukim.finki.phd.model.enumerations.EnglishProofStatus;
import mk.ukim.finki.phd.model.enumerations.HumanDecision;
import mk.ukim.finki.phd.model.enumerations.RejectionReason;
import mk.ukim.finki.phd.model.admission.AdmissionList;
import mk.ukim.finki.phd.model.admission.AdmissionListEntry;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.admission.PriorEducation;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.service.admission.AcademicReviewService;
import mk.ukim.finki.phd.service.admission.AdmissionListService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.BDDMockito.then;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/** The council's screens, rendered for real — a broken expression fails these at render time. */
@WebMvcTest(CouncilController.class)
@Import({SecurityConfig.class, mk.ukim.finki.phd.web.common.ErrorKeys.class})
class CouncilControllerTest {

    @Autowired MockMvc mvc;

    @MockBean AcademicReviewService academicReview;
    @MockBean mk.ukim.finki.phd.service.admission.AdmissionListService admissionLists;
    @MockBean mk.ukim.finki.phd.service.common.CallService calls;
    @MockBean CurrentUser currentUser;

    /** Every call now carries the actor (V36); a test that cares who it is overrides this. */
    @org.junit.jupiter.api.BeforeEach
    void actingAsTheCouncil() {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.SP_COUNCIL));
        given(currentUser.requireUsername()).willReturn("sovet");
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void the_queue_lists_who_is_waiting_at_the_academic_gate() throws Exception {
        given(academicReview.awaitingAcademicReview(any(), any())).willReturn(List.of(application()));

        mvc.perform(get("/council/queue"))
                .andExpect(status().isOk())
                .andExpect(view().name("council/queue"))
                .andExpect(content().string(containsString("INF-0001")))
                .andExpect(content().string(containsString("Ана Стојанова")))
                .andExpect(content().string(containsString("/council/applications/1")));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void the_eligibility_screen_shows_the_summed_ects_and_the_lowest_gpa() throws Exception {
        given(academicReview.caseFor(eq(1L), any(), any())).willReturn(eligibilityCase());

        String html = mvc.perform(get("/council/applications/1"))
                .andExpect(status().isOk())
                .andExpect(view().name("council/eligibility"))
                .andReturn().getResponse().getContentAsString();

        // 180 + 120 summed, and 7.90 — the LOWER cycle, not the 8.50 average. If this ever
        // renders 8.50 the screen is showing a number Art. 21 never uses.
        org.assertj.core.api.Assertions.assertThat(html).contains("300");
        org.assertj.core.api.Assertions.assertThat(html).contains("7.90");
        org.assertj.core.api.Assertions.assertThat(html).doesNotContain("8.50");
        // the already-recorded outcome per condition comes back with it
        org.assertj.core.api.Assertions.assertThat(html).contains("value=\"PROVEN\"");
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void a_failed_condition_renders_its_reason_not_just_the_word_not_met() throws Exception {
        given(academicReview.caseFor(eq(1L), any(), any())).willReturn(eligibilityCase());

        mvc.perform(get("/council/applications/1"))
                .andExpect(status().isOk())
                // "неисполнет" alone does not tell the reviewer anything actionable
                .andExpect(content().string(containsString("недоволен просек по циклус")));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void an_open_case_offers_saving_and_concluding_as_two_separate_acts() throws Exception {
        given(academicReview.caseFor(eq(1L), any(), any())).willReturn(eligibilityCase());

        mvc.perform(get("/council/applications/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/council/applications/1/save")))
                .andExpect(content().string(containsString("/council/applications/1/decide")));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void saving_keeps_the_reviewer_on_the_case() throws Exception {
        given(currentUser.requireUsername()).willReturn("sovet");

        mvc.perform(post("/council/applications/1/save").with(csrf())
                        .param("englishProof", "UNVERIFIED")
                        .param("appropriateness", "PENDING")
                        .param("additionalConditions", "APPROVED"))
                .andExpect(redirectedUrl("/council/applications/1"))
                .andExpect(flash().attribute("noticeKey", "council.saved.assessment"));

        then(academicReview).should().saveAssessment(1L, EnglishProofStatus.UNVERIFIED,
                HumanDecision.PENDING, HumanDecision.APPROVED, HumanDecision.PENDING, ActorRole.SP_COUNCIL, "sovet");
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void a_decided_case_is_history_not_a_form() throws Exception {
        Application decided = application();
        decided.setStatus("INELIGIBLE");
        decided.setEligibilityOutcome("INELIGIBLE");
        decided.setEligibilityEvaluatedBy("sovet");
        decided.setEligibilityEvaluatedAt(Instant.parse("2030-05-01T10:00:00Z"));
        given(academicReview.caseFor(eq(1L), any(), any())).willReturn(eligibilityCase(false, decided));

        mvc.perform(get("/council/applications/1"))
                .andExpect(status().isOk())
                // no way to re-save: the form would overwrite the recorded decision
                .andExpect(content().string(not(containsString("/council/applications/1/decide"))))
                .andExpect(content().string(not(containsString("name=\"appropriateness\""))))
                // and it says what was decided, by whom
                .andExpect(content().string(containsString("Запишана одлука")))
                .andExpect(content().string(containsString("sovet")));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void the_decided_list_shows_outcomes_and_links_back_into_each_case() throws Exception {
        Application decided = application();
        decided.setStatus("INELIGIBLE");
        decided.setEligibilityOutcome("INELIGIBLE");
        given(academicReview.decidedApplications(any(), any())).willReturn(List.of(decided));

        mvc.perform(get("/council/decided"))
                .andExpect(status().isOk())
                .andExpect(view().name("council/decided"))
                .andExpect(content().string(containsString("INF-0001")))
                .andExpect(content().string(containsString("не ги исполнува условите")))
                .andExpect(content().string(containsString("/council/applications/1")));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void deciding_conclusively_returns_the_reviewer_to_the_queue() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.SP_COUNCIL));
        given(currentUser.requireUsername()).willReturn("sovet");
        given(academicReview.decide(eq(1L), any(), any(), any(), any(), any(), any()))
                .willReturn(new EligibilityEvaluation(List.of(
                        ConditionResult.met(ConditionCode.U1), ConditionResult.met(ConditionCode.U2),
                        ConditionResult.met(ConditionCode.U3), ConditionResult.met(ConditionCode.U4),
                        ConditionResult.met(ConditionCode.U5))));

        mvc.perform(post("/council/applications/1/decide").with(csrf())
                        .param("englishProof", "PROVEN")
                        .param("appropriateness", "APPROVED")
                        .param("additionalConditions", "APPROVED"))
                .andExpect(redirectedUrl("/council/queue"))
                .andExpect(flash().attribute("noticeKey", "council.decided.eligible"));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void an_undecided_case_keeps_the_reviewer_on_the_screen() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.SP_COUNCIL));
        given(currentUser.requireUsername()).willReturn("sovet");
        // U4 still open — the one outcome where there is more for this reviewer to do here.
        given(academicReview.decide(eq(1L), any(), any(), any(), any(), any(), any()))
                .willReturn(new EligibilityEvaluation(List.of(
                        ConditionResult.met(ConditionCode.U1), ConditionResult.met(ConditionCode.U2),
                        ConditionResult.met(ConditionCode.U3), ConditionResult.pending(ConditionCode.U4),
                        ConditionResult.met(ConditionCode.U5))));

        mvc.perform(post("/council/applications/1/decide").with(csrf())
                        .param("englishProof", "PROVEN")
                        .param("appropriateness", "PENDING")
                        .param("additionalConditions", "APPROVED"))
                .andExpect(redirectedUrl("/council/applications/1"))
                .andExpect(flash().attribute("noticeKey", "council.saved.pending"));
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void the_coordinator_sees_the_queue_but_not_the_code() throws Exception {
        given(academicReview.awaitingAcademicReview(any(), any())).willReturn(List.of(application()));

        // Art. 26(3): the шифра is known only to the candidate and the совет (RC.3).
        mvc.perform(get("/council/queue"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Ана Стојанова")))
                .andExpect(content().string(not(containsString("INF-0001"))));
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void the_coordinator_prepares_an_assessment_but_the_council_concludes_it() throws Exception {
        // Art. 11, 23(1), 27(2): concluding the check and forming the листи are acts of the
        // совет (RC.1). The координатор keeps the queue and "save", nothing that decides.
        given(currentUser.requireUsername()).willReturn("koordinator");

        mvc.perform(post("/council/applications/1/save").with(csrf())
                        .param("englishProof", "PROVEN")
                        .param("appropriateness", "PENDING")
                        .param("additionalConditions", "APPROVED"))
                .andExpect(redirectedUrl("/council/applications/1"));
        mvc.perform(post("/council/applications/1/decide").with(csrf())
                        .param("englishProof", "PROVEN")
                        .param("appropriateness", "APPROVED")
                        .param("additionalConditions", "APPROVED"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/council/programmes")).andExpect(status().isForbidden());
        mvc.perform(get("/council/programmes/1")).andExpect(status().isForbidden());
        mvc.perform(post("/council/programmes/1/form").with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post("/council/programmes/1/publish").with(csrf())).andExpect(status().isForbidden());
    }

    // ── TX.9: a координатор is bound to their own programmes ────────────────────────────

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void the_services_are_asked_as_the_person_acting_not_only_as_a_role() throws Exception {
        // The scoping lives in the services (V36), so what this screen owes them is the
        // actor on every call — the reading ones included.
        given(currentUser.role()).willReturn(Optional.of(ActorRole.COORDINATOR));
        given(currentUser.requireUsername()).willReturn("koordinator");
        given(calls.allCalls()).willReturn(List.of(application().getCallStudyProgram().getCall()));

        mvc.perform(get("/council/queue")).andExpect(status().isOk());
        mvc.perform(get("/council/decided")).andExpect(status().isOk());
        // The list screens are the совет's alone since RC.1 (V39).

        then(academicReview).should().awaitingAcademicReview(ActorRole.COORDINATOR, "koordinator");
        then(academicReview).should().decidedApplications(ActorRole.COORDINATOR, "koordinator");
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void a_case_on_another_programme_is_forbidden_not_shown() throws Exception {
        given(academicReview.caseFor(eq(1L), any(), any()))
                .willThrow(new org.springframework.security.access.AccessDeniedException("other programme"));
        given(admissionLists.preliminary(eq(1L), any(), any()))
                .willThrow(new org.springframework.security.access.AccessDeniedException("other programme"));

        mvc.perform(get("/council/applications/1")).andExpect(status().isForbidden());
        mvc.perform(get("/council/programmes/1")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void deciding_a_case_on_another_programme_is_forbidden() throws Exception {
        given(academicReview.decide(eq(1L), any(), any(), any(), any(), any(), any()))
                .willThrow(new org.springframework.security.access.AccessDeniedException("other programme"));

        mvc.perform(post("/council/applications/1/decide").with(csrf())
                        .param("englishProof", "PROVEN")
                        .param("appropriateness", "APPROVED")
                        .param("additionalConditions", "APPROVED"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void a_candidate_cannot_reach_the_academic_gate() throws Exception {
        mvc.perform(get("/council/queue")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void the_ranking_screen_shows_the_places_the_criteria_and_a_place_box_per_candidate() throws Exception {
        Application a = application();
        given(calls.callStudyProgram(1L)).willReturn(a.getCallStudyProgram());
        given(admissionLists.preliminary(eq(1L), any(), any())).willReturn(new AdmissionListService.PreliminaryView(
                Optional.empty(), Optional.empty(), List.of(), List.of(),
                List.of(new AdmissionListService.Candidate(a, new java.math.BigDecimal("300"),
                        new java.math.BigDecimal("8.50"), false)),
                List.of(), 3, Map.of()));

        mvc.perform(get("/council/programmes/1"))
                .andExpect(status().isOk())
                .andExpect(view().name("council/preliminary"))
                // the совет ranks; the number of places is stated, not hidden
                .andExpect(content().string(containsString("rank_1")))
                .andExpect(content().string(containsString("INF-0001")))
                .andExpect(content().string(containsString("Просек и релевантност")));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void a_ranking_that_is_not_a_complete_order_is_reported_not_guessed_at() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.SP_COUNCIL));
        given(currentUser.requireUsername()).willReturn("sovet");
        willThrow(new IllegalArgumentException("gap"))
                .given(admissionLists).buildPreliminaryLists(eq(1L), any(), any(), any());

        mvc.perform(post("/council/programmes/1/form").with(csrf())
                        .param("rank_1", "1").param("rank_2", "1"))
                .andExpect(flash().attribute("errorKey", "council.lists.error.ranking"));
    }

    @Test
    @WithMockUser(username = "sovet", roles = "SP_COUNCIL")
    void the_formed_lists_are_shown_by_code_and_never_by_name() throws Exception {
        Application a = application();
        AdmissionList admitted = new AdmissionList();
        admitted.setId(1L);
        admitted.setListType("PRELIMINARY_ADMITTED");
        AdmissionListEntry entry = new AdmissionListEntry();
        entry.setApplication(a);
        entry.setRank(1);
        given(calls.callStudyProgram(1L)).willReturn(a.getCallStudyProgram());
        given(admissionLists.preliminary(eq(1L), any(), any())).willReturn(new AdmissionListService.PreliminaryView(
                Optional.of(admitted), Optional.empty(), List.of(entry), List.of(),
                List.of(), List.of(), 3, Map.of()));

        mvc.perform(get("/council/programmes/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("INF-0001")))
                // Art. 26(3): the листа is шифра and rank, never the candidate's name
                .andExpect(content().string(not(containsString("Ана Стојанова"))));
    }

    // ---- fixtures ----------------------------------------------------------

    private Application application() {
        StudyProgram program = new StudyProgram();
        program.setCode("INF");
        program.setName("Информатика");
        program.setNameEn("Informatics");

        Call call = new Call();
        call.setId(1L);
        call.setAcademicYear("2030/2031");
        call.setName("Конкурс");

        CallStudyProgram csp = new CallStudyProgram();
        csp.setId(1L);
        csp.setCall(call);
        csp.setStudyProgram(program);
        csp.setEctsMin(new BigDecimal("300"));
        csp.setEctsMinIntegrated(new BigDecimal("360"));
        csp.setGpaMin(new BigDecimal("8.00"));
        csp.setEnglishLevelMin("B2");
        call.setSelectionCriteria("Просек и релевантност на истражувачкиот интерес.");

        Candidate candidate = new Candidate();
        candidate.setId(1L);
        candidate.setFirstName("Ана");
        candidate.setLastName("Стојанова");
        candidate.setDateOfBirth(LocalDate.parse("1998-04-12"));

        Application application = new Application();
        application.setId(1L);
        application.setApplicationCode("INF-0001");
        application.setStatus("UNDER_ACADEMIC_REVIEW");
        application.setSubmittedAt(Instant.parse("2030-04-20T10:00:00Z"));
        application.setCandidate(candidate);
        application.setCallStudyProgram(csp);
        return application;
    }

    private AcademicReviewService.EligibilityCase eligibilityCase() {
        return eligibilityCase(true);
    }

    private AcademicReviewService.EligibilityCase eligibilityCase(boolean open) {
        return eligibilityCase(open, application());
    }

    private AcademicReviewService.EligibilityCase eligibilityCase(boolean open, Application application) {
        return new AcademicReviewService.EligibilityCase(
                application,
                List.of(priorStudy("FIRST_CYCLE", "180", "7.90"),
                        priorStudy("SECOND_CYCLE", "120", "9.10")),
                new BigDecimal("300"),
                Optional.of(new BigDecimal("7.90")),
                false,
                List.of(ConditionResult.met(ConditionCode.U1),
                        ConditionResult.notMet(ConditionCode.U2, RejectionReason.INSUFFICIENT_GPA),
                        ConditionResult.met(ConditionCode.U3),
                        ConditionResult.pending(ConditionCode.U4),
                        ConditionResult.pending(ConditionCode.U5)),
                open,
                true,
                EnglishProofStatus.PROVEN,
                HumanDecision.APPROVED,
                HumanDecision.APPROVED,
                HumanDecision.REJECTED);
    }

    private PriorEducation priorStudy(String kind, String ects, String gpa) {
        PriorEducation pe = new PriorEducation();
        pe.setKind(kind);
        pe.setInstitution("ФИНКИ");
        pe.setProgramName("Софтверско инженерство");
        pe.setEcts(new BigDecimal(ects));
        pe.setGpa(new BigDecimal(gpa));
        pe.setTaughtInEnglish(false);
        pe.setCompletedOn(LocalDate.parse("2020-07-01"));
        return pe;
    }
}
