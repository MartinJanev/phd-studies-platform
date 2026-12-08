package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.model.admission.Appeal;
import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.model.exceptions.AppealAlreadyFiledException;
import mk.ukim.finki.phd.model.exceptions.AppealWindowClosedException;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.admission.AppealRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.common.CallRepository;
import mk.ukim.finki.phd.repository.common.CallStudyProgramRepository;
import mk.ukim.finki.phd.repository.common.CandidateRepository;
import mk.ukim.finki.phd.repository.common.StudyProgramRepository;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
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

/**
 * Приговор (Art. 28), filing side — T4.1/T4.2/T1.1 against real PostgreSQL.
 *
 * <p>Applications are inserted straight into a late status rather than walked through the
 * whole funnel: V2's guard covers UPDATEs of status and deliberately not INSERTs (its own
 * header says so), and reaching PRELIMINARY_REJECTED legitimately would need the V4
 * eligibility results too, which are another slice's subject.
 */
@SpringBootTest
@Testcontainers
class AppealFilingTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired AppealService appeals;
    @Autowired AppealRepository appealRepository;
    @Autowired ApplicationRepository applications;
    @Autowired StudyProgramRepository studyPrograms;
    @Autowired CallRepository calls;
    @Autowired CallStudyProgramRepository callStudyPrograms;
    @Autowired CandidateRepository candidates;
    @Autowired AppUserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;

    /** A конкурс whose рок за приговор is still open. */
    private Long openCsp;
    /** A конкурс whose every рок has passed — for the V16 window guard. */
    private Long closedCsp;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE app_user, appeal_document, appeal, application_status_change,
                     prior_education, application, call_study_program, candidate, call,
                     study_program RESTART IDENTITY CASCADE
            """);

        StudyProgram sp = new StudyProgram();
        sp.setCode("INF"); sp.setName("Информатика"); sp.setNameEn("Informatics");
        sp.setDurationYears((short) 3); sp.setTotalEcts(new BigDecimal("180")); sp.setActive(true);
        sp = studyPrograms.save(sp);

        openCsp = programmeOn(call("2026/2027", 2030), sp);
        closedCsp = programmeOn(call("2020/2021", 2020), sp);

        candidateUser("ana", "ana@example.mk", "1204998455012");
        candidateUser("bob", "bob@example.mk", "0101997455013");
    }

    /** Deadlines land in {@code year}; publication stays 5+ months before teaching (Art. 20(4)). */
    private Call call(String academicYear, int year) {
        Call c = new Call();
        c.setAcademicYear(academicYear); c.setName("Конкурс"); c.setNameEn("Call");
        c.setStatus("PUBLISHED");
        c.setOrganizerUnit("ФИНКИ, УКИМ");
        c.setSelectionCriteria("Просек и релевантност на истражувачкиот интерес.");
        c.setPublishedOn(LocalDate.of(year, 3, 1));
        c.setTeachingStartsOn(LocalDate.of(year, 10, 1));
        c.setSubmissionDeadline(Instant.parse(year + "-04-30T21:59:00Z"));
        c.setPreliminaryListDate(Instant.parse(year + "-05-15T10:00:00Z"));
        c.setAppealDeadline(Instant.parse(year + "-05-25T21:59:00Z"));
        c.setFinalListDate(Instant.parse(year + "-06-10T10:00:00Z"));
        c.setEnrollmentDeadline(Instant.parse(year + "-09-15T21:59:00Z"));
        return calls.save(c);
    }

    private Long programmeOn(Call c, StudyProgram sp) {
        CallStudyProgram csp = new CallStudyProgram();
        csp.setCall(c); csp.setStudyProgram(sp); csp.setAvailableSlots(10);
        csp.setTuitionAmount(new BigDecimal("60000")); csp.setTuitionCurrency("MKD");
        csp.setEctsMin(new BigDecimal("300")); csp.setEctsMinIntegrated(new BigDecimal("360"));
        csp.setGpaMin(new BigDecimal("8.00")); csp.setEnglishLevelMin("B2");
        return callStudyPrograms.save(csp).getId();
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

    /** An application for {@code username}, inserted directly in {@code status}. */
    private Long application(String username, Long cspId, String status, String code, int year) {
        Long candidateId = users.findByUsernameIgnoreCase(username).orElseThrow()
                .getCandidate().getId();
        jdbc.update("""
                INSERT INTO application (candidate_id, call_study_program_id, application_code,
                                         status, submitted_at)
                VALUES (?, ?, ?, ?, ?::timestamptz)
                """, candidateId, cspId, code, status, year + "-04-20 10:00:00+02");
        return jdbc.queryForObject(
                "SELECT id FROM application WHERE application_code = ?", Long.class, code);
    }

    @Test
    void filing_records_the_appeal_and_moves_the_application_to_appeal_submitted() {
        Long id = application("ana", openCsp, "PRELIMINARY_REJECTED", "INF-2026-AAAAAA", 2030);

        appeals.file(id, "ana", "ELIGIBILITY", "  Просекот е пресметан погрешно.  ", null);

        assertThat(applications.findById(id).orElseThrow().getStatus()).isEqualTo("APPEAL_SUBMITTED");

        Appeal appeal = appealRepository.findByApplicationId(id).orElseThrow();
        // The contested outcome is the one held BEFORE the transition, not APPEAL_SUBMITTED.
        assertThat(appeal.getPreliminaryStatus()).isEqualTo("PRELIMINARY_REJECTED");
        assertThat(appeal.getAppealTypeCode()).isEqualTo("ELIGIBILITY");
        assertThat(appeal.getRationale()).isEqualTo("Просекот е пресметан погрешно.");
        assertThat(appeal.getSubmittedAt()).isNotNull();
        assertThat(appeal.getDecision()).isNull();

        // Invariant 6: the transition is audited, with the candidate as the actor.
        String actor = jdbc.queryForObject("""
                SELECT actor_user FROM application_status_change
                 WHERE application_id = ? AND to_status = 'APPEAL_SUBMITTED'
                """, String.class, id);
        assertThat(actor).isEqualTo("ana");
    }

    @Test
    void an_ineligible_outcome_is_appealable_too() {
        // Decision D1, and the reason appeal_preliminary_status_ck permits two values.
        Long id = application("ana", openCsp, "INELIGIBLE", "INF-2026-BBBBBB", 2030);

        appeals.file(id, "ana", "PROCEDURAL", "Документите беа приложени навреме.", null);

        assertThat(appealRepository.findByApplicationId(id).orElseThrow().getPreliminaryStatus())
                .isEqualTo("INELIGIBLE");
    }

    @Test
    void an_outcome_that_is_not_appealable_is_refused() {
        // V2 grants → APPEAL_SUBMITTED only from PRELIMINARY_REJECTED and INELIGIBLE.
        Long id = application("ana", openCsp, "SUBMITTED", "INF-2026-CCCCCC", 2030);

        assertThatThrownBy(() -> appeals.file(id, "ana", "OTHER", "Сакам приговор.", null))
                .isInstanceOf(TransitionNotAllowedException.class);
        assertThat(appealRepository.findByApplicationId(id)).isEmpty();
    }

    @Test
    void filing_past_the_appeal_deadline_is_refused() {
        Long id = application("ana", closedCsp, "PRELIMINARY_REJECTED", "INF-2020-DDDDDD", 2020);

        assertThatThrownBy(() -> appeals.file(id, "ana", "RANKING", "Задоцнет приговор.", null))
                .isInstanceOf(AppealWindowClosedException.class);
        // The status change is rolled back with it — no half-filed приговор.
        assertThat(applications.findById(id).orElseThrow().getStatus())
                .isEqualTo("PRELIMINARY_REJECTED");
    }

    @Test
    void the_database_refuses_a_late_appeal_even_without_the_service() {
        // V16's appeal_window_tg is the authority; the service check above only makes the
        // refusal legible. Inserting directly is the only way to reach the trigger.
        Long id = application("ana", closedCsp, "APPEAL_SUBMITTED", "INF-2020-EEEEEE", 2020);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO appeal (application_id, appeal_type_code, preliminary_status,
                                    rationale, submitted_at)
                VALUES (?, 'OTHER', 'PRELIMINARY_REJECTED', 'x', now())
                """, id)).isInstanceOf(Exception.class);
    }

    @Test
    void only_one_appeal_may_be_filed_per_application() {
        Long id = application("ana", openCsp, "PRELIMINARY_REJECTED", "INF-2026-FFFFFF", 2030);
        appeals.file(id, "ana", "ELIGIBILITY", "Прв приговор.", null);

        // Explicitly NOT left to the transition guard: V2 returns early when the new status
        // equals the old one, so the second attempt would slip through as a no-op and then
        // record APPEAL_SUBMITTED as the contested outcome.
        assertThatThrownBy(() -> appeals.file(id, "ana", "OTHER", "Втор приговор.", null))
                .isInstanceOf(AppealAlreadyFiledException.class);

        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM appeal WHERE application_id = ?", Long.class, id);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void the_database_refuses_a_second_appeal_even_without_the_service() {
        // appeal_application_uq is the authority behind the check above (Art. 28: one приговор).
        Long id = application("ana", openCsp, "PRELIMINARY_REJECTED", "INF-2026-JJJJJJ", 2030);
        appeals.file(id, "ana", "ELIGIBILITY", "Прв приговор.", null);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO appeal (application_id, appeal_type_code, preliminary_status,
                                    rationale, submitted_at)
                VALUES (?, 'OTHER', 'PRELIMINARY_REJECTED', 'x', now())
                """, id)).isInstanceOf(Exception.class);
    }

    @Test
    void the_database_check_refuses_an_invalid_preliminary_status_value() {
        // Authority: appeal_preliminary_status_ck (V8).
        Long id = application("ana", openCsp, "PRELIMINARY_REJECTED", "INF-2026-KKKKKK", 2030);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO appeal (application_id, appeal_type_code, preliminary_status,
                                    rationale, submitted_at)
                VALUES (?, 'OTHER', 'SUBMITTED', 'x', now())
                """, id)).isInstanceOf(Exception.class);
    }

    @Test
    void a_blank_rationale_is_refused() {
        // Art. 28(2): приговорот се поднесува во писмена форма. NOT NULL would accept "".
        Long id = application("ana", openCsp, "PRELIMINARY_REJECTED", "INF-2026-GGGGGG", 2030);

        assertThatThrownBy(() -> appeals.file(id, "ana", "OTHER", "   ", null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void a_candidate_cannot_appeal_another_candidates_application() {
        Long id = application("ana", openCsp, "PRELIMINARY_REJECTED", "INF-2026-HHHHHH", 2030);

        assertThatThrownBy(() -> appeals.file(id, "bob", "OTHER", "Не е моја пријава.", null))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void evidence_cannot_be_added_once_the_council_has_ruled() {
        Long id = application("ana", openCsp, "PRELIMINARY_REJECTED", "INF-2026-IIIIII", 2030);
        appeals.file(id, "ana", "ELIGIBILITY", "Образложение.", null);
        jdbc.update("""
                UPDATE appeal SET decision = 'REJECTED', decided_by = 'sovet', decided_at = now()
                 WHERE application_id = ?
                """, id);

        // Art. 28(3): the ruling is конечна, so there is nothing left to support.
        assertThatThrownBy(() -> appeals.attachEvidence(id, "ana", null))
                .isInstanceOf(IllegalStateException.class);
    }
}
