package mk.ukim.finki.phd.web.enrollment.enrollment;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.enrollment.StudyContract;
import mk.ukim.finki.phd.model.enrollment.StudyContractSignature;
import mk.ukim.finki.phd.model.enrollment.StudyContractSignatureId;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.enrollment.EnrollmentService;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.SignatoryRole;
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
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Renders the enrollment screens for real.
 *
 * <p>Slice 5 originally shipped with two fatal expression errors on one row of
 * {@code enrollment/detail.html} — a {@code # {} } that Thymeleaf cannot parse, and a
 * {@code role.name()} inside a SpEL selection, where the evaluation root is the element and
 * not the model. The whole suite stayed green because no test had ever rendered a template.
 * These tests exist so that cannot happen again: a broken expression fails them at render
 * time, which is why they assert on markup rather than only on the model.
 */
@WebMvcTest(EnrollmentController.class)
@Import(SecurityConfig.class)
class EnrollmentControllerTest {

    @Autowired MockMvc mvc;

    @MockBean EnrollmentService enrollment;
    @MockBean CurrentUser currentUser;

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void detail_renders_a_row_for_each_of_the_three_art_32_signatures() throws Exception {
        StudyContract contract = contract();
        given(currentUser.role()).willReturn(Optional.of(ActorRole.CANDIDATE));
        given(currentUser.requireUsername()).willReturn("ana");
        given(enrollment.acceptedApplicationsForCandidate("ana")).willReturn(List.of(contract.getApplication()));
        given(enrollment.contractForDisplay(eq(1L), any(), any())).willReturn(Optional.of(contract));
        given(enrollment.signaturesFor(1L)).willReturn(List.of(signature(contract, SignatoryRole.STUDENT, "ana")));
        given(enrollment.dossierForDisplay(1L)).willReturn(Optional.empty());

        mvc.perform(get("/enrollment/1"))
                .andExpect(status().isOk())
                .andExpect(view().name("enrollment/detail"))
                .andExpect(content().string(containsString("DS-1-0001")))
                // the STUDENT row resolves through signaturesByRole ...
                .andExpect(content().string(containsString("ana")))
                // ... and HEAD and DEAN render as unsigned rather than throwing
                .andExpect(content().string(containsString("class=\"missing\"")));
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void a_signed_row_offers_to_withdraw_and_the_sign_button_goes_away() throws Exception {
        StudyContract contract = contract();
        given(currentUser.role()).willReturn(Optional.of(ActorRole.CANDIDATE));
        given(currentUser.requireUsername()).willReturn("ana");
        given(enrollment.acceptedApplicationsForCandidate("ana")).willReturn(List.of(contract.getApplication()));
        given(enrollment.contractForDisplay(eq(1L), any(), any())).willReturn(Optional.of(contract));
        given(enrollment.signaturesFor(1L)).willReturn(List.of(signature(contract, SignatoryRole.STUDENT, "ana")));
        given(enrollment.dossierForDisplay(1L)).willReturn(Optional.empty());

        mvc.perform(get("/enrollment/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/enrollment/1/unsign")))
                // already signed as студент, so nothing left to sign
                .andExpect(content().string(not(containsString("/enrollment/1/sign"))));
    }

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void the_sluzba_is_offered_no_signature_only_the_dean_signs() throws Exception {
        // Art. 32(2): the декан signs. The служба used to affix it (RC.2).
        StudyContract contract = contract();
        given(currentUser.role()).willReturn(Optional.of(ActorRole.ADMIN_OFFICE));
        given(currentUser.requireUsername()).willReturn("sluzba");
        given(enrollment.contractForDisplay(eq(1L), any(), any())).willReturn(Optional.of(contract));
        given(enrollment.signaturesFor(1L)).willReturn(List.of());
        given(enrollment.dossierForDisplay(1L)).willReturn(Optional.empty());

        mvc.perform(get("/enrollment/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/enrollment/1/sign"))));
    }

    @Test
    @WithMockUser(username = "dekan", roles = "DEAN")
    void the_dean_reaches_the_contract_and_may_sign_it() throws Exception {
        StudyContract contract = contract();
        given(currentUser.role()).willReturn(Optional.of(ActorRole.DEAN));
        given(currentUser.requireUsername()).willReturn("dekan");
        given(enrollment.contractForDisplay(eq(1L), any(), any())).willReturn(Optional.of(contract));
        given(enrollment.signaturesFor(1L)).willReturn(List.of());
        given(enrollment.dossierForDisplay(1L)).willReturn(Optional.empty());

        mvc.perform(get("/enrollment/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/enrollment/1/sign")));
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void an_enrolled_student_is_offered_no_way_to_withdraw_a_signature() throws Exception {
        StudyContract contract = contract();
        contract.getApplication().setStatus("ENROLLED");
        DoctoralStudent dossier = new DoctoralStudent();
        dossier.setApplication(contract.getApplication());
        dossier.setMatriculationNumber("M-2030-001");
        dossier.setEnrolledAt(Instant.parse("2030-09-03T10:00:00Z"));

        given(currentUser.role()).willReturn(Optional.of(ActorRole.CANDIDATE));
        given(currentUser.requireUsername()).willReturn("ana");
        given(enrollment.acceptedApplicationsForCandidate("ana")).willReturn(List.of(contract.getApplication()));
        given(enrollment.contractForDisplay(eq(1L), any(), any())).willReturn(Optional.of(contract));
        given(enrollment.signaturesFor(1L)).willReturn(List.of(
                signature(contract, SignatoryRole.STUDENT, "ana"),
                signature(contract, SignatoryRole.HEAD, "koordinator"),
                signature(contract, SignatoryRole.DEAN, "dekan")));
        given(enrollment.dossierForDisplay(1L)).willReturn(Optional.of(dossier));

        mvc.perform(get("/enrollment/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("M-2030-001")))
                .andExpect(content().string(not(containsString("/enrollment/1/unsign"))));
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "COORDINATOR")
    void staff_see_who_they_are_contracting_with_but_never_the_code() throws Exception {
        StudyContract contract = contract();
        given(currentUser.role()).willReturn(Optional.of(ActorRole.COORDINATOR));
        given(currentUser.requireUsername()).willReturn("koordinator");
        given(enrollment.contractsAwaitingEnrollment(ActorRole.COORDINATOR, "koordinator")).willReturn(List.of(contract));

        // Art. 32(2) makes the раководител a signatory, so the screen names the candidate.
        // Art. 26(3) makes the шифра known only to the candidate and the совет: shown beside
        // the name it would de-anonymise the published листи (RC.3).
        mvc.perform(get("/enrollment"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("INF-0001"))))
                .andExpect(content().string(containsString("Ана Стојанова")));

        given(enrollment.contractForDisplay(eq(1L), any(), any())).willReturn(Optional.of(contract));
        given(enrollment.signaturesFor(1L)).willReturn(List.of());
        given(enrollment.dossierForDisplay(1L)).willReturn(Optional.empty());

        mvc.perform(get("/enrollment/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("INF-0001"))))
                .andExpect(content().string(containsString("Ана Стојанова")));
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void a_candidate_is_not_shown_a_name_column_on_their_own_list() throws Exception {
        StudyContract contract = contract();
        given(currentUser.role()).willReturn(Optional.of(ActorRole.CANDIDATE));
        given(currentUser.requireUsername()).willReturn("ana");
        given(enrollment.acceptedApplicationsForCandidate("ana")).willReturn(List.of(contract.getApplication()));
        given(enrollment.applicationIdsWithContract(anyCollection())).willReturn(Set.of());

        mvc.perform(get("/enrollment"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Ана Стојанова"))));
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void detail_redirects_instead_of_throwing_when_no_contract_exists_yet() throws Exception {
        StudyContract contract = contract();
        given(currentUser.role()).willReturn(Optional.of(ActorRole.CANDIDATE));
        given(currentUser.requireUsername()).willReturn("ana");
        given(enrollment.acceptedApplicationsForCandidate("ana")).willReturn(List.of(contract.getApplication()));
        given(enrollment.contractForDisplay(eq(1L), any(), any())).willReturn(Optional.empty());

        mvc.perform(get("/enrollment/1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/enrollment"))
                .andExpect(flash().attribute("errorKey", "enrollment.error.noContract"));
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void list_offers_to_generate_a_contract_only_while_none_exists() throws Exception {
        StudyContract contract = contract();
        given(currentUser.role()).willReturn(Optional.of(ActorRole.CANDIDATE));
        given(currentUser.requireUsername()).willReturn("ana");
        given(enrollment.acceptedApplicationsForCandidate("ana")).willReturn(List.of(contract.getApplication()));
        given(enrollment.applicationIdsWithContract(anyCollection())).willReturn(Set.of());

        mvc.perform(get("/enrollment"))
                .andExpect(status().isOk())
                .andExpect(view().name("enrollment/list"))
                .andExpect(content().string(containsString("/enrollment/1/contract")))
                .andExpect(content().string(not(containsString("href=\"/enrollment/1\""))));
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void list_links_to_the_contract_once_it_has_been_generated() throws Exception {
        StudyContract contract = contract();
        given(currentUser.role()).willReturn(Optional.of(ActorRole.CANDIDATE));
        given(currentUser.requireUsername()).willReturn("ana");
        given(enrollment.acceptedApplicationsForCandidate("ana")).willReturn(List.of(contract.getApplication()));
        given(enrollment.applicationIdsWithContract(anyCollection())).willReturn(Set.of(1L));

        mvc.perform(get("/enrollment"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/enrollment/1\"")))
                .andExpect(content().string(not(containsString("/enrollment/1/contract"))));
    }

    // ---- fixtures ----------------------------------------------------------

    private StudyContract contract() {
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

        Candidate candidate = new Candidate();
        candidate.setId(1L);
        candidate.setFirstName("Ана");
        candidate.setLastName("Стојанова");
        candidate.setDateOfBirth(LocalDate.parse("1998-04-12"));

        Application application = new Application();
        application.setId(1L);
        application.setApplicationCode("INF-0001");
        application.setStatus("FINAL_ACCEPTED");
        application.setCandidate(candidate);
        application.setCallStudyProgram(csp);

        StudyContract contract = new StudyContract();
        contract.setId(1L);
        contract.setApplication(application);
        contract.setContractNumber("DS-1-0001");
        contract.setGeneratedAt(Instant.parse("2030-09-01T10:00:00Z"));
        return contract;
    }

    private StudyContractSignature signature(StudyContract contract, SignatoryRole role, String signedBy) {
        StudyContractSignature signature = new StudyContractSignature();
        signature.setId(new StudyContractSignatureId(contract.getId(), role.name()));
        signature.setStudyContract(contract);
        signature.setSignedBy(signedBy);
        signature.setSignedAt(Instant.parse("2030-09-02T10:00:00Z"));
        return signature;
    }
}
