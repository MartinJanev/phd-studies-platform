package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import mk.ukim.finki.phd.model.enumerations.RejectionReason;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.common.CallRepository;
import mk.ukim.finki.phd.repository.common.CallStudyProgramRepository;
import mk.ukim.finki.phd.repository.common.CandidateRepository;
import mk.ukim.finki.phd.service.common.ApplicationTransitionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Slice 1 end to end: draft → prior education → submit, against real PostgreSQL. */
@SpringBootTest
@Testcontainers
class CandidateApplicationServiceTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired CandidateApplicationService service;
    @Autowired ApplicationTransitionService transitions;
    @Autowired mk.ukim.finki.phd.repository.common.StudyProgramRepository studyPrograms;
    @Autowired CallRepository calls;
    @Autowired CallStudyProgramRepository callStudyPrograms;
    @Autowired CandidateRepository candidates;
    @Autowired AppUserRepository users;
    @Autowired ApplicationRepository applications;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;
    @Autowired mk.ukim.finki.phd.web.common.ErrorKeys errorKeys;

    private Long cspId;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE app_user, application_status_change, prior_education, application,
                     call_study_program, candidate, call, study_program RESTART IDENTITY CASCADE
            """);

        StudyProgram sp = new StudyProgram();
        sp.setCode("INF"); sp.setName("Информатика"); sp.setNameEn("Informatics");
        sp.setDurationYears((short) 3); sp.setTotalEcts(new BigDecimal("180")); sp.setActive(true);
        sp = studyPrograms.save(sp);

        Call c = new Call();
        c.setAcademicYear("2026/2027"); c.setName("Конкурс"); c.setNameEn("Call");
        c.setStatus("PUBLISHED");
        // Art. 20(5), required of a published конкурс since V15.
        c.setOrganizerUnit("ФИНКИ, УКИМ");
        c.setSelectionCriteria("Просек и релевантност на истражувачкиот интерес.");
        c.setPublishedOn(LocalDate.of(2026, 3, 1));
        c.setTeachingStartsOn(LocalDate.of(2030, 10, 1));
        c.setSubmissionDeadline(Instant.parse("2030-04-30T21:59:00Z"));
        c.setPreliminaryListDate(Instant.parse("2030-05-15T10:00:00Z"));
        c.setAppealDeadline(Instant.parse("2030-05-25T21:59:00Z"));
        c.setFinalListDate(Instant.parse("2030-06-10T10:00:00Z"));
        c.setEnrollmentDeadline(Instant.parse("2030-09-15T21:59:00Z"));
        c = calls.save(c);

        CallStudyProgram csp = new CallStudyProgram();
        csp.setCall(c); csp.setStudyProgram(sp); csp.setAvailableSlots(10);
        csp.setTuitionAmount(new BigDecimal("60000")); csp.setTuitionCurrency("MKD");
        csp.setEctsMin(new BigDecimal("300")); csp.setEctsMinIntegrated(new BigDecimal("360"));
        csp.setGpaMin(new BigDecimal("8.00")); csp.setEnglishLevelMin("B2");
        cspId = callStudyPrograms.save(csp).getId();

        candidateUser("ana", "ana@example.mk", "1204998455012");
        candidateUser("bob", "bob@example.mk", "0101997455013");
    }

    private void candidateUser(String username, String email, String idNumber) {
        Candidate c = new Candidate();
        c.setFirstName("Име"); c.setLastName("Презиме"); c.setEmail(email);
        c.setDateOfBirth(LocalDate.of(1998, 4, 12)); c.setCitizenship("MK");
        c.setIdentityDocumentType("NATIONAL_ID"); c.setIdentityDocumentNumber(idNumber);
        c = candidates.save(c);

        AppUser u = new AppUser();
        u.setUsername(username); u.setPasswordHash(encoder.encode("x"));
        u.setFullName("Test"); u.setEmail(email); u.setRole("CANDIDATE");
        u.setCandidate(c); u.setActive(true);
        users.save(u);
    }

    @Test
    void a_draft_starts_with_no_code_and_no_submission_instant() {
        Application a = service.createDraft("ana", cspId, "Машинско учење");
        assertThat(a.getStatus()).isEqualTo("DRAFT");
        assertThat(a.getApplicationCode()).isNull();
        assertThat(a.getSubmittedAt()).isNull();
    }

    @Test
    void submitting_assigns_a_code_and_moves_to_submitted() {
        Long id = service.createDraft("ana", cspId, null).getId();
        service.addPriorEducation(id, "ana", "FIRST_CYCLE", "ФИНКИ", "Информатика",
                new BigDecimal("180"), new BigDecimal("8.50"), false, LocalDate.of(2020, 6, 1));

        service.submit(id, "ana");

        Application reloaded = applications.findById(id).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo("SUBMITTED");
        assertThat(reloaded.getApplicationCode()).startsWith("INF-2026-");
        assertThat(reloaded.getSubmittedAt()).isNotNull();

        // the guarded transition wrote the audit row, with the candidate as actor
        String actor = jdbc.queryForObject(
                "SELECT actor_user FROM application_status_change WHERE application_id = ?",
                String.class, id);
        assertThat(actor).isEqualTo("ana");
    }

    /**
     * TX.16: the code is {@code <programme>-YYYY-XXXXXX}, and a programme code may be as long as
     * {@code study_program.code} allows (32). It used to land in a VARCHAR(16), so any programme
     * code of five characters or more made every submission fail as "transition rejected".
     */
    @Test
    void a_programme_code_of_the_maximum_length_still_gets_an_application_code() {
        String longest = "К".repeat(32);
        jdbc.update("UPDATE study_program SET code = ?", longest);
        Long id = service.createDraft("ana", cspId, null).getId();

        service.submit(id, "ana");

        assertThat(applications.findById(id).orElseThrow().getApplicationCode())
                .startsWith(longest + "-2026-").hasSize(32 + "-2026-".length() + 6);
    }

    /**
     * TX.13: Hibernate writes every column on UPDATE, so without a version two edits made from
     * the same starting state silently overwrite each other — the second save wins and the
     * first edit is lost. With @Version the second, stale save is refused instead.
     */
    @Test
    void two_edits_from_the_same_stale_copy_cannot_both_be_saved() {
        Long id = service.createDraft("ana", cspId, null).getId();
        Application mine = applications.findById(id).orElseThrow();
        Application theirs = applications.findById(id).orElseThrow();

        theirs.setResearchInterest("their edit");
        applications.save(theirs);
        mine.setResearchInterest("my edit, made from the state before theirs");

        assertThatThrownBy(() -> applications.save(mine))
                .isInstanceOf(org.springframework.dao.OptimisticLockingFailureException.class);
        assertThat(applications.findById(id).orElseThrow().getResearchInterest()).isEqualTo("their edit");
    }

    /**
     * TX.2: the allowed formats are a foreign key (appdoc_format_fk, V5). A refused upload
     * used to show the candidate the raw PostgreSQL text; it now resolves to a message of its
     * own, whatever the layers of Spring and Hibernate wrapped around it.
     */
    @Test
    void a_disallowed_document_format_is_answered_with_its_own_message() {
        Long id = service.createDraft("ana", cspId, null).getId();
        var text = new org.springframework.mock.web.MockMultipartFile(
                "file", "cv.txt", "text/plain", "not a pdf".getBytes());

        Throwable refused = org.assertj.core.api.Assertions.catchThrowable(
                () -> service.uploadDocument(id, "ana", "DIPLOMA", text));

        assertThat(refused).isNotNull();
        assertThat(errorKeys.of(refused, "candidate.error.upload")).isEqualTo("constraint.appdoc_format_fk");
    }

    @Test
    void a_candidate_cannot_open_another_candidates_application() {
        Long id = service.createDraft("ana", cspId, null).getId();
        assertThatThrownBy(() -> service.myApplication(id, "bob"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void the_same_cycle_cannot_be_declared_twice() {
        Long id = service.createDraft("ana", cspId, null).getId();
        service.addPriorEducation(id, "ana", "FIRST_CYCLE", "ФИНКИ", "Информатика",
                new BigDecimal("180"), new BigDecimal("8.50"), false, LocalDate.of(2020, 6, 1));

        assertThatThrownBy(() -> service.addPriorEducation(id, "ana", "FIRST_CYCLE", "Друг", "x",
                new BigDecimal("180"), new BigDecimal("9.00"), false, LocalDate.of(2019, 6, 1)))
                .isInstanceOf(Exception.class);   // DB unique (application, kind)
    }

    @Test
    void an_already_submitted_application_cannot_be_submitted_again() {
        Long id = service.createDraft("ana", cspId, null).getId();
        service.submit(id, "ana");
        assertThatThrownBy(() -> service.submit(id, "ana"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void codes_are_unpredictable_so_they_do_not_leak_submission_order() {
        Long a = service.createDraft("ana", cspId, null).getId();
        Long b = service.createDraft("bob", cspId, null).getId();
        service.submit(a, "ana");
        service.submit(b, "bob");

        String codeA = applications.findById(a).orElseThrow().getApplicationCode();
        String codeB = applications.findById(b).orElseThrow().getApplicationCode();
        assertThat(codeA).isNotEqualTo(codeB);
    }

    @Test
    void prior_education_can_be_corrected_and_removed_while_the_application_is_a_draft() {
        Long id = service.createDraft("ana", cspId, null).getId();
        service.addPriorEducation(id, "ana", "FIRST_CYCLE", "ФИНКИ", "СИИС",
                new BigDecimal("180"), new BigDecimal("8.50"), false, LocalDate.parse("2020-07-01"));
        Long peId = service.priorEducation(id, "ana").get(0).getId();

        service.updatePriorEducation(id, "ana", peId, "FIRST_CYCLE", "ПМФ", "Математика",
                new BigDecimal("240"), new BigDecimal("9.10"), true, LocalDate.parse("2021-07-01"));

        var corrected = service.priorEducation(id, "ana").get(0);
        assertThat(corrected.getInstitution()).isEqualTo("ПМФ");
        assertThat(corrected.getEcts()).isEqualByComparingTo(new BigDecimal("240"));
        assertThat(corrected.getGpa()).isEqualByComparingTo(new BigDecimal("9.10"));
        assertThat(corrected.getTaughtInEnglish()).isTrue();

        service.deletePriorEducation(id, "ana", peId);
        assertThat(service.priorEducation(id, "ana")).isEmpty();
    }

    @Test
    void prior_education_is_frozen_once_the_application_leaves_draft() {
        Long id = service.createDraft("ana", cspId, null).getId();
        service.addPriorEducation(id, "ana", "FIRST_CYCLE", "ФИНКИ", "СИИС",
                new BigDecimal("300"), new BigDecimal("9.00"), true, LocalDate.parse("2020-07-01"));
        Long peId = service.priorEducation(id, "ana").get(0).getId();
        service.submit(id, "ana");

        // These rows are what U1 and U2 are computed from (Art. 21). After submission they are
        // the basis of somebody's decision, not the candidate's to revise.
        assertThatThrownBy(() -> service.updatePriorEducation(id, "ana", peId, "FIRST_CYCLE",
                "ПМФ", "Математика", new BigDecimal("60"), new BigDecimal("6.00"), false,
                LocalDate.parse("2021-07-01")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.deletePriorEducation(id, "ana", peId))
                .isInstanceOf(IllegalStateException.class);

        assertThat(service.priorEducation(id, "ana")).hasSize(1);
        assertThat(service.priorEducation(id, "ana").get(0).getInstitution()).isEqualTo("ФИНКИ");
    }

    @Test
    void a_candidate_cannot_edit_a_prior_study_that_is_not_on_their_application() {
        Long mine = service.createDraft("ana", cspId, null).getId();
        service.addPriorEducation(mine, "ana", "FIRST_CYCLE", "ФИНКИ", "СИИС",
                new BigDecimal("180"), new BigDecimal("8.50"), false, LocalDate.parse("2020-07-01"));
        Long peId = service.priorEducation(mine, "ana").get(0).getId();

        // Owning the application is not the same as owning the row named in the URL.
        Long other = service.createDraft("bob", cspId, null).getId();
        assertThatThrownBy(() -> service.deletePriorEducation(other, "bob", peId))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(service.priorEducation(mine, "ana")).hasSize(1);
    }

    // ---- TX.4: the status history the candidate sees -------------------------

    @Test
    void a_draft_has_no_status_history_yet() {
        Long id = service.createDraft("ana", cspId, null).getId();
        assertThat(service.statusHistory(id, "ana")).isEmpty();
    }

    @Test
    void the_status_history_lists_every_step_oldest_first_with_the_acting_role() {
        Long id = service.createDraft("ana", cspId, null).getId();
        service.submit(id, "ana");
        transitions.transition(id, ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW,
                ActorRole.ADMIN_OFFICE, "sluzba");
        transitions.transition(id, ApplicationStatus.INELIGIBLE, ActorRole.ADMIN_OFFICE, "sluzba",
                RejectionReason.INCOMPLETE_DOCUMENTS, "internal note, not for the candidate");

        var history = service.statusHistory(id, "ana");

        assertThat(history).extracting(CandidateApplicationService.StatusStep::toStatus)
                .containsExactly("SUBMITTED", "UNDER_ADMINISTRATIVE_REVIEW", "INELIGIBLE");
        assertThat(history).extracting(CandidateApplicationService.StatusStep::actorRole)
                .containsExactly("CANDIDATE", "ADMIN_OFFICE", "ADMIN_OFFICE");
        assertThat(history.get(0).fromStatus()).isEqualTo("DRAFT");
        assertThat(history.get(0).changedAt()).isNotNull();
        // The structured reason is the candidate's to know — it is what they would appeal.
        assertThat(history.get(0).reasonCode()).isNull();
        assertThat(history.get(2).reasonCode()).isEqualTo("INCOMPLETE_DOCUMENTS");
    }

    @Test
    void a_candidate_cannot_read_another_candidates_status_history() {
        Long id = service.createDraft("ana", cspId, null).getId();
        service.submit(id, "ana");

        assertThatThrownBy(() -> service.statusHistory(id, "bob"))
                .isInstanceOf(AccessDeniedException.class);
    }
}
