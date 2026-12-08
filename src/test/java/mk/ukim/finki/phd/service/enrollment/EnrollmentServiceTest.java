package mk.ukim.finki.phd.service.enrollment;

import mk.ukim.finki.phd.service.common.ApplicationTransitionService;

import mk.ukim.finki.phd.model.enrollment.StudyContract;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import mk.ukim.finki.phd.model.exceptions.EnrollmentAlreadyConfirmedException;
import mk.ukim.finki.phd.model.exceptions.EnrollmentWindowClosedException;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Slice 5: exercises the V6 guards through the real PostgreSQL status machine. */
@SpringBootTest
@Testcontainers
class EnrollmentServiceTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired EnrollmentService service;
    @Autowired ApplicationTransitionService transitions;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE application_status_change, doctoral_student, study_contract_signature, study_contract,
                     mentor_consent, call_study_program_mentor, application, app_user, mentor,
                     candidate, call_study_program, call, professor, study_program RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Informatika','Informatics',3,180);
            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (1,'2030/2031','Call','Call','PUBLISHED',DATE '2030-03-01',DATE '2030-10-01',
                    TIMESTAMPTZ '2030-04-30 21:59Z',TIMESTAMPTZ '2030-05-15 10:00Z',
                    TIMESTAMPTZ '2030-05-25 21:59Z',TIMESTAMPTZ '2030-06-10 10:00Z',
                    TIMESTAMPTZ '2030-09-15 21:59Z','FINKI','Selection criteria');
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2');
            -- The person and the accreditation are separate rows since V22.
            INSERT INTO professor (id, first_name, last_name, email) VALUES (1,'M','Mentor','m@example.mk');
            INSERT INTO mentor (id, professor_id) VALUES (1,1);
            INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1,1,5);
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ana','A','ana@example.mk',DATE '1998-04-12','MK','NATIONAL_ID','120'),
                   (2,'Bojan','B','bojan@example.mk',DATE '1997-01-01','MK','NATIONAL_ID','130');
            INSERT INTO app_user (username,password_hash,full_name,email,role,candidate_id,active)
            VALUES ('ana','x','Ana A','ana@example.mk','CANDIDATE',1,TRUE),
                   ('bojan','x','Bojan B','bojan@example.mk','CANDIDATE',2,TRUE);
            INSERT INTO app_user (username,password_hash,full_name,email,role,active)
            VALUES ('dekan','x','Декан','dekan@finki.mk','DEAN',TRUE),
                   ('sluzba','x','Служба','sluzba@finki.mk','ADMIN_OFFICE',TRUE);
            INSERT INTO application (id,candidate_id,call_study_program_id,application_code,status,submitted_at,proposed_mentor_id)
            VALUES (1,1,1,'INF-0001','FINAL_ACCEPTED',now(),1),
                   (2,2,1,NULL,'DRAFT',NULL,NULL);
            INSERT INTO mentor_consent (application_id,mentor_id,stage,granted) VALUES (1,1,'FINAL',TRUE);
            """);
        // A конкурс whose every рок has passed, for the V17 enrollment-window guard. Its
        // candidate is FINAL_ACCEPTED with a fully-signed договор, so the only thing left
        // standing between them and ENROLLED is the deadline.
        jdbc.execute("""
            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (2,'2020/2021','Call','Call','PUBLISHED',DATE '2020-03-01',DATE '2020-10-01',
                    TIMESTAMPTZ '2020-04-30 21:59Z',TIMESTAMPTZ '2020-05-15 10:00Z',
                    TIMESTAMPTZ '2020-05-25 21:59Z',TIMESTAMPTZ '2020-06-10 10:00Z',
                    TIMESTAMPTZ '2020-09-15 21:59Z','FINKI','Selection criteria');
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (2,2,1,10,60000,300,360,8.00,'B2');
            -- History: this конкурс's рок за пријавување is over, and V47 closes the list
            -- then (Art. 46(2)). A fixture writes it with the documented hatch.
            SET app.admin_override = 'true';
            INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (2,1,5);
            RESET app.admin_override;
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (3,'Vera','V','vera@example.mk',DATE '1996-02-11','MK','NATIONAL_ID','140');
            INSERT INTO app_user (username,password_hash,full_name,email,role,candidate_id,active)
            VALUES ('vera','x','Vera V','vera@example.mk','CANDIDATE',3,TRUE);
            INSERT INTO application (id,candidate_id,call_study_program_id,application_code,status,submitted_at,proposed_mentor_id)
            VALUES (3,3,2,'INF-2020-0003','FINAL_ACCEPTED',TIMESTAMPTZ '2020-04-20 10:00Z',1);
            INSERT INTO mentor_consent (application_id,mentor_id,stage,granted) VALUES (3,1,'FINAL',TRUE);
            """);
        service.generateContract(3L, "vera", null);
        service.sign(3L, ActorRole.CANDIDATE, "vera");
        service.sign(3L, ActorRole.COORDINATOR, "coordinator");
        service.sign(3L, ActorRole.DEAN, "dekan");
    }

    @Test
    void contract_is_only_generated_for_the_candidates_final_acceptance() {
        assertThatThrownBy(() -> service.generateContract(2L, "bojan", null))
                .isInstanceOf(IllegalStateException.class);

        var contract = service.generateContract(1L, "ana", "ready");
        assertThat(contract.getContractNumber()).startsWith("DS-1-");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM study_contract WHERE application_id = 1", Integer.class)).isEqualTo(1);
    }

    @Test
    void only_the_dean_signs_as_the_dean() {
        // Art. 32(2): the договор is signed by the раководител, the декан and the student. A
        // click by the служба (or the administrator) is not the dean's signature (RC.2).
        service.generateContract(1L, "ana", null);

        assertThatThrownBy(() -> service.sign(1L, ActorRole.ADMIN_OFFICE, "sluzba"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.sign(1L, ActorRole.SYSTEM_ADMIN, "admin"))
                .isInstanceOf(AccessDeniedException.class);

        // study_contract_signature_dean_tg: nor can anyone write the row by hand
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by)
                SELECT id, 'DEAN', 'sluzba' FROM study_contract WHERE application_id = 1
                """))
                .hasStackTraceContaining("чл. 32");

        service.sign(1L, ActorRole.DEAN, "dekan");
        assertThat(jdbc.queryForObject(
                """
                SELECT s.signed_by FROM study_contract_signature s
                  JOIN study_contract c ON c.id = s.study_contract_id
                 WHERE c.application_id = 1 AND s.signatory_role = 'DEAN'
                """, String.class))
                .isEqualTo("dekan");
    }

    @Test
    void enrollment_requires_all_three_signatures_then_creates_an_audited_dossier() {
        service.generateContract(1L, "ana", null);
        assertThatThrownBy(() -> service.enroll(1L, "ana"))
                .isInstanceOf(TransitionNotAllowedException.class);

        service.sign(1L, ActorRole.CANDIDATE, "ana");
        service.sign(1L, ActorRole.COORDINATOR, "coordinator");
        service.sign(1L, ActorRole.DEAN, "dekan");
        var student = service.enroll(1L, "ana");

        // Art. 89(1): the служба keeps the матична книга, so the number is assigned, never
        // typed by the candidate (RC.11, doctoral_student_matriculation_tg): programme, year
        // of enrollment, sequence.
        assertThat(student.getMatriculationNumber()).matches("INF-\\d{4}-\\d{4}");
        assertThat(jdbc.queryForObject("SELECT status FROM application WHERE id = 1", String.class))
                .isEqualTo("ENROLLED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM application_status_change WHERE application_id=1 AND to_status='ENROLLED'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT study_program_name FROM doctoral_student_full WHERE application_id=1", String.class))
                .isEqualTo("Informatika");
    }

    @Test
    void the_staff_queue_is_fetched_deeply_enough_to_render_after_the_transaction_closes() {
        service.generateContract(1L, "ana", null);

        List<StudyContract> awaiting = service.contractsAwaitingEnrollment();

        // enrollment/list.html walks this whole path, and by then the service transaction is
        // over: spring.jpa.open-in-view=false. Anything still lazy here is a
        // LazyInitializationException in the browser rather than a test failure — and a
        // render test with a mocked service cannot see it, because its objects are plain
        // POJOs. Touching the graph outside the transaction is what catches it.
        assertThat(awaiting).isNotEmpty();
        awaiting.forEach(contract -> {
            assertThat(contract.getApplication().getCallStudyProgram().getStudyProgram().getName())
                    .isEqualTo("Informatika");
            assertThat(contract.getApplication().getCallStudyProgram().getCall().getAcademicYear())
                    .isNotBlank();
            assertThat(contract.getApplication().getCandidate().getFirstName()).isNotBlank();
        });
    }

    @Test
    void enrolling_past_the_enrollment_deadline_is_refused() {
        // Art. 30: the рок за запишување is утврден со Конкурсот. Application 3 is
        // FINAL_ACCEPTED with all three Art. 32(2) signatures, so the deadline is the only
        // thing refusing.
        assertThatThrownBy(() -> service.enroll(3L, "vera"))
                .isInstanceOf(EnrollmentWindowClosedException.class);

        assertThat(jdbc.queryForObject("SELECT status FROM application WHERE id = 3", String.class))
                .isEqualTo("FINAL_ACCEPTED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM doctoral_student WHERE application_id = 3", Integer.class))
                .isEqualTo(0);
    }

    @Test
    void the_database_refuses_a_late_enrollment_even_without_the_service() {
        // V17's application_zenroll_window_tg is the authority; the service check above only
        // makes the refusal legible. Going through the transition service skips that check
        // and reaches the trigger — which binds SYSTEM_ADMIN too (V10 is god mode over
        // transitions only).
        // Asserting on the trigger's own message, not merely "something threw": the move is
        // legal in every other respect here, so a bare Exception assertion would still pass
        // if V17 were dropped and something unrelated failed instead.
        assertThatThrownBy(() ->
                transitions.transition(3L, ApplicationStatus.ENROLLED, ActorRole.SYSTEM_ADMIN, "admin"))
                .hasStackTraceContaining("past the конкурс enrollment deadline");

        assertThat(jdbc.queryForObject("SELECT status FROM application WHERE id = 3", String.class))
                .isEqualTo("FINAL_ACCEPTED");
    }

    @Test
    void a_signature_can_be_withdrawn_and_re_affixed_while_the_contract_is_preparatory() {
        service.generateContract(1L, "ana", null);
        service.sign(1L, ActorRole.COORDINATOR, "coordinator");
        assertThat(signatureCount(1L)).isEqualTo(1);

        service.withdrawSignature(1L, ActorRole.COORDINATOR, "coordinator");
        assertThat(signatureCount(1L)).isEqualTo(0);

        // and it can be given again — withdrawal is a correction, not a bar
        service.sign(1L, ActorRole.COORDINATOR, "coordinator");
        assertThat(signatureCount(1L)).isEqualTo(1);
    }

    @Test
    void a_role_may_only_withdraw_its_own_signature() {
        service.generateContract(1L, "ana", null);
        service.sign(1L, ActorRole.CANDIDATE, "ana");

        // COORDINATOR maps to HEAD, which has not signed — it cannot reach the студент's row.
        assertThatThrownBy(() -> service.withdrawSignature(1L, ActorRole.COORDINATOR, "coordinator"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(signatureCount(1L)).isEqualTo(1);

        // and a role with no Art. 32(2) signature at all cannot withdraw anything
        assertThatThrownBy(() -> service.withdrawSignature(1L, ActorRole.MENTOR, "mentor"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void a_signature_cannot_be_withdrawn_once_the_student_is_enrolled() {
        service.generateContract(1L, "ana", null);
        service.sign(1L, ActorRole.CANDIDATE, "ana");
        service.sign(1L, ActorRole.COORDINATOR, "coordinator");
        service.sign(1L, ActorRole.DEAN, "dekan");
        service.enroll(1L, "ana");

        assertThatThrownBy(() -> service.withdrawSignature(1L, ActorRole.COORDINATOR, "coordinator"))
                .isInstanceOf(EnrollmentAlreadyConfirmedException.class);
        assertThat(signatureCount(1L)).isEqualTo(3);
    }

    @Test
    void a_reversed_enrollment_that_left_its_dossier_behind_still_blocks_withdrawal() {
        // Found by clicking: SYSTEM_ADMIN rolled an application back out of ENROLLED, and
        // doctoral_student survived it — V6 guard 3 checks only at INSERT. A status-only test
        // would then let the signatures behind a matriculated student be edited.
        service.generateContract(1L, "ana", null);
        service.sign(1L, ActorRole.CANDIDATE, "ana");
        service.sign(1L, ActorRole.COORDINATOR, "coordinator");
        service.sign(1L, ActorRole.DEAN, "dekan");
        service.enroll(1L, "ana");

        // V49: leaving ENROLLED needs a written reason.
        transitions.transition(1L, ApplicationStatus.FINAL_ACCEPTED, ActorRole.SYSTEM_ADMIN, "admin",
                null, "reversing an enrollment entered by mistake");
        assertThat(jdbc.queryForObject("SELECT status FROM application WHERE id = 1", String.class))
                .isEqualTo("FINAL_ACCEPTED");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM doctoral_student WHERE application_id = 1", Integer.class))
                .isEqualTo(1);   // the orphan the override leaves behind — see TASKS.md TX.8

        assertThatThrownBy(() -> service.withdrawSignature(1L, ActorRole.COORDINATOR, "coordinator"))
                .isInstanceOf(EnrollmentAlreadyConfirmedException.class);
        assertThat(signatureCount(1L)).isEqualTo(3);
    }

    @Test
    void the_database_freezes_the_signatures_of_an_enrolled_student_even_without_the_service() {
        // V18's scs_no_change_after_enrollment_tg is the authority: V6 checks the three
        // signatures only at the moment of the transition, so a later DELETE would leave an
        // ENROLLED student whose договор carries two. Asserting the trigger's own message,
        // not merely that something threw.
        service.generateContract(1L, "ana", null);
        service.sign(1L, ActorRole.CANDIDATE, "ana");
        service.sign(1L, ActorRole.COORDINATOR, "coordinator");
        service.sign(1L, ActorRole.DEAN, "dekan");
        service.enroll(1L, "ana");

        assertThatThrownBy(() -> jdbc.update("""
                DELETE FROM study_contract_signature
                 WHERE study_contract_id = (SELECT id FROM study_contract WHERE application_id = 1)
                   AND signatory_role = 'HEAD'
                """))
                .hasStackTraceContaining("cannot be changed once the student is enrolled");
        assertThat(signatureCount(1L)).isEqualTo(3);
    }

    private Integer signatureCount(Long applicationId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM study_contract_signature scs
                  JOIN study_contract sc ON sc.id = scs.study_contract_id
                 WHERE sc.application_id = ?
                """, Integer.class, applicationId);
    }

    @Test
    void database_rejects_a_dossier_before_enrollment_and_duplicate_matriculation_numbers() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO doctoral_student (application_id, matriculation_number) VALUES (1, 'M-1')"))
                .isInstanceOf(DataIntegrityViolationException.class);

        service.generateContract(1L, "ana", null);
        service.sign(1L, ActorRole.CANDIDATE, "ana");
        service.sign(1L, ActorRole.COORDINATOR, "coordinator");
        service.sign(1L, ActorRole.DEAN, "dekan");
        service.enroll(1L, "ana");

        jdbc.update("DELETE FROM application WHERE id = 2");
        jdbc.update("""
                INSERT INTO application (id,candidate_id,call_study_program_id,application_code,status,submitted_at,proposed_mentor_id)
                VALUES (2,2,1,'INF-0002','FINAL_ACCEPTED',now(),1)
                """);
        jdbc.update("INSERT INTO mentor_consent (application_id,mentor_id,stage,granted) VALUES (2,1,'FINAL',TRUE)");
        service.generateContract(2L, "bojan", null);
        service.sign(2L, ActorRole.CANDIDATE, "bojan");
        service.sign(2L, ActorRole.COORDINATOR, "coordinator");
        service.sign(2L, ActorRole.DEAN, "dekan");
        service.enroll(2L, "bojan");

        assertThat(jdbc.queryForObject(
                "SELECT count(DISTINCT matriculation_number) FROM doctoral_student", Integer.class))
                .as("each enrollment is assigned its own number")
                .isEqualTo(2);
        assertThatThrownBy(() -> jdbc.update("""
                UPDATE doctoral_student
                   SET matriculation_number = (SELECT matriculation_number FROM doctoral_student WHERE application_id = 1)
                 WHERE application_id = 2
                """))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
