package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.model.enumerations.EligibilityOutcome;
import mk.ukim.finki.phd.model.enumerations.EnglishProofStatus;
import mk.ukim.finki.phd.model.enumerations.HumanDecision;
import mk.ukim.finki.phd.model.enumerations.StudyKind;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.admission.ApplicationConditionResult;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.admission.PriorEducation;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.repository.admission.ApplicationConditionResultRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.common.CallRepository;
import mk.ukim.finki.phd.repository.common.CallStudyProgramRepository;
import mk.ukim.finki.phd.repository.common.CandidateRepository;
import mk.ukim.finki.phd.repository.admission.PriorEducationRepository;
import mk.ukim.finki.phd.repository.common.StudyProgramRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test for {@link EligibilityService} against a real PostgreSQL 17 — the
 * bridge from the pure rules to the database. @Transactional rolls each test back, so
 * they are isolated. apps.flush() forces the outcome UPDATE so the V4 consistency
 * trigger actually runs.
 */
@SpringBootTest
@Testcontainers
@Transactional
class EligibilityServiceTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired EligibilityService service;
    @Autowired StudyProgramRepository studyPrograms;
    @Autowired CallRepository calls;
    @Autowired CallStudyProgramRepository callStudyPrograms;
    @Autowired CandidateRepository candidates;
    @Autowired ApplicationRepository applications;
    @Autowired PriorEducationRepository priorEducations;
    @Autowired ApplicationConditionResultRepository conditionResults;

    @Test
    void records_eligible_with_exception_for_the_art21_headline_case() {
        Application a = newApplication();
        addPriorEd(a, StudyKind.FIRST_CYCLE, "180", "7.90", false);
        addPriorEd(a, StudyKind.SECOND_CYCLE, "120", "9.10", false);

        var evaluation = service.evaluateAndRecord(
                a.getId(), EnglishProofStatus.PROVEN, HumanDecision.APPROVED, HumanDecision.APPROVED,
                HumanDecision.APPROVED, "sovet.k");   // the совет grants the 7.50 exception where it applies
        applications.flush();

        assertThat(evaluation.outcome()).contains(EligibilityOutcome.ELIGIBLE_WITH_EXCEPTION);

        Application reloaded = applications.findById(a.getId()).orElseThrow();
        assertThat(reloaded.getEligibilityOutcome()).isEqualTo("ELIGIBLE_WITH_EXCEPTION");
        assertThat(reloaded.getEligibilityEvaluatedBy()).isEqualTo("sovet.k");
        assertThat(reloaded.getEligibilityEvaluatedAt()).isNotNull();

        var results = conditionResults.findByApplicationId(a.getId());
        assertThat(results).hasSize(5);
        assertThat(outcomeOf(results, "U2")).isEqualTo("MET_WITH_EXCEPTION");
    }

    @Test
    void records_ineligible_with_a_structured_reason() {
        Application a = newApplication();
        addPriorEd(a, StudyKind.FIRST_CYCLE, "180", "7.40", false); // below even the 7.50 floor
        addPriorEd(a, StudyKind.SECOND_CYCLE, "120", "9.10", false);

        var evaluation = service.evaluateAndRecord(
                a.getId(), EnglishProofStatus.PROVEN, HumanDecision.APPROVED, HumanDecision.APPROVED,
                HumanDecision.APPROVED, "sovet.k");   // the совет grants the 7.50 exception where it applies
        applications.flush();

        assertThat(evaluation.outcome()).contains(EligibilityOutcome.INELIGIBLE);
        assertThat(applications.findById(a.getId()).orElseThrow().getEligibilityOutcome()).isEqualTo("INELIGIBLE");

        var u2 = conditionResults.findByApplicationIdAndConditionCode(a.getId(), "U2").orElseThrow();
        assertThat(u2.getOutcome()).isEqualTo("NOT_MET");
        assertThat(u2.getReasonCode()).isEqualTo("INSUFFICIENT_GPA");
    }

    @Test
    void leaves_the_outcome_unset_while_a_condition_is_pending() {
        Application a = newApplication();
        addPriorEd(a, StudyKind.FIRST_CYCLE, "180", "9.00", false);
        addPriorEd(a, StudyKind.SECOND_CYCLE, "120", "9.00", false);

        // U4 (appropriateness) still pending → cannot conclude
        var evaluation = service.evaluateAndRecord(
                a.getId(), EnglishProofStatus.PROVEN, HumanDecision.PENDING, HumanDecision.APPROVED,
                HumanDecision.APPROVED, "sovet.k");   // the совет grants the 7.50 exception where it applies
        applications.flush();

        assertThat(evaluation.outcome()).isEmpty();
        assertThat(applications.findById(a.getId()).orElseThrow().getEligibilityOutcome()).isNull();

        var u4 = conditionResults.findByApplicationIdAndConditionCode(a.getId(), "U4").orElseThrow();
        assertThat(u4.getOutcome()).isEqualTo("PENDING");
        assertThat(u4.getEvaluatedAt()).isNull();
    }

    // ---- seeding helpers --------------------------------------------------

    private Application newApplication() {
        StudyProgram sp = new StudyProgram();
        sp.setCode("INF");
        sp.setName("Информатика");
        sp.setNameEn("Informatics");
        sp.setDurationYears((short) 3);
        sp.setTotalEcts(new BigDecimal("180"));
        sp.setActive(true);
        sp = studyPrograms.save(sp);

        Call c = new Call();
        c.setAcademicYear("2026/2027");
        c.setName("Конкурс");
        c.setNameEn("Call");
        c.setStatus("PUBLISHED");
        // Art. 20(5), required of a published конкурс since V15.
        c.setOrganizerUnit("ФИНКИ, УКИМ");
        c.setSelectionCriteria("Просек и релевантност на истражувачкиот интерес.");
        c.setPublishedOn(LocalDate.parse("2026-03-01"));
        c.setTeachingStartsOn(LocalDate.parse("2026-10-01"));
        c.setSubmissionDeadline(Instant.parse("2026-04-30T21:59:00Z"));
        c.setPreliminaryListDate(Instant.parse("2026-05-15T10:00:00Z"));
        c.setAppealDeadline(Instant.parse("2026-05-25T21:59:00Z"));
        c.setFinalListDate(Instant.parse("2026-06-10T10:00:00Z"));
        c.setEnrollmentDeadline(Instant.parse("2026-09-15T21:59:00Z"));
        c = calls.save(c);

        CallStudyProgram csp = new CallStudyProgram();
        csp.setCall(c);
        csp.setStudyProgram(sp);
        csp.setAvailableSlots(10);
        csp.setTuitionAmount(new BigDecimal("60000"));
        csp.setTuitionCurrency("MKD");
        csp.setEctsMin(new BigDecimal("300"));
        csp.setEctsMinIntegrated(new BigDecimal("360"));
        csp.setGpaMin(new BigDecimal("8.00"));
        csp.setGpaMinException(new BigDecimal("7.50"));
        csp.setGpaExceptionConditions("Објавен научен труд од областа.");
        csp.setEnglishLevelMin("B2");
        csp = callStudyPrograms.save(csp);

        Candidate cand = new Candidate();
        cand.setFirstName("Ана");
        cand.setLastName("Стојанова");
        cand.setEmail("ana@example.mk");
        cand.setDateOfBirth(LocalDate.parse("1998-04-12"));
        cand.setCitizenship("MK");
        cand.setIdentityDocumentType("NATIONAL_ID");
        cand.setIdentityDocumentNumber("1204998455012");
        cand = candidates.save(cand);

        Application a = new Application();
        a.setCandidate(cand);
        a.setCallStudyProgram(csp);
        // At the academic gate: the only status under which V38 lets the outcome be written.
        a.setStatus("UNDER_ACADEMIC_REVIEW");
        a.setApplicationCode("INF-0001");
        a.setSubmittedAt(Instant.parse("2026-04-20T08:00:00Z"));
        return applications.save(a);
    }

    private void addPriorEd(Application a, StudyKind kind, String ects, String gpa, boolean english) {
        PriorEducation pe = new PriorEducation();
        pe.setApplication(a);
        pe.setKind(kind.name());
        pe.setInstitution("ФИНКИ");
        pe.setProgramName("Информатика");
        pe.setEcts(new BigDecimal(ects));
        pe.setGpa(new BigDecimal(gpa));
        pe.setTaughtInEnglish(english);
        pe.setCompletedOn(LocalDate.parse("2020-06-01"));
        priorEducations.save(pe);
    }

    private static String outcomeOf(java.util.List<ApplicationConditionResult> results, String code) {
        return results.stream()
                .filter(r -> r.getConditionCode().equals(code))
                .findFirst().orElseThrow()
                .getOutcome();
    }
}
