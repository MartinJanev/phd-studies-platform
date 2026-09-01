package mk.ukim.finki.phd.service;

import mk.ukim.finki.phd.workflow.ActorRole;
import mk.ukim.finki.phd.workflow.TransitionNotAllowedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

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
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE application_status_change, doctoral_student, study_contract_signature, study_contract,
                     mentor_consent, call_study_program_mentor, application, app_user, mentor,
                     candidate, call_study_program, call, study_program RESTART IDENTITY CASCADE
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
            INSERT INTO mentor (id, first_name, last_name, email) VALUES (1,'M','Mentor','m@example.mk');
            INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1,1,5);
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ana','A','ana@example.mk',DATE '1998-04-12','MK','NATIONAL_ID','120'),
                   (2,'Bojan','B','bojan@example.mk',DATE '1997-01-01','MK','NATIONAL_ID','130');
            INSERT INTO app_user (username,password_hash,full_name,email,role,candidate_id,active)
            VALUES ('ana','x','Ana A','ana@example.mk','CANDIDATE',1,TRUE),
                   ('bojan','x','Bojan B','bojan@example.mk','CANDIDATE',2,TRUE);
            INSERT INTO application (id,candidate_id,call_study_program_id,application_code,status,submitted_at,proposed_mentor_id)
            VALUES (1,1,1,'INF-0001','FINAL_ACCEPTED',now(),1),
                   (2,2,1,NULL,'DRAFT',NULL,NULL);
            INSERT INTO mentor_consent (application_id,mentor_id,stage,granted) VALUES (1,1,'FINAL',TRUE);
            """);
    }

    @Test
    void contract_is_only_generated_for_the_candidates_final_acceptance() {
        assertThatThrownBy(() -> service.generateContract(2L, "bojan", null))
                .isInstanceOf(IllegalStateException.class);

        var contract = service.generateContract(1L, "ana", "ready");
        assertThat(contract.getContractNumber()).startsWith("DS-1-");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM study_contract", Integer.class)).isEqualTo(1);
    }

    @Test
    void enrollment_requires_all_three_signatures_then_creates_an_audited_dossier() {
        service.generateContract(1L, "ana", null);
        assertThatThrownBy(() -> service.enroll(1L, "ana", "M-2030-001"))
                .isInstanceOf(TransitionNotAllowedException.class);

        service.sign(1L, ActorRole.CANDIDATE, "ana");
        service.sign(1L, ActorRole.COORDINATOR, "coordinator");
        service.sign(1L, ActorRole.ADMIN_OFFICE, "dean-office");
        var student = service.enroll(1L, "ana", "M-2030-001");

        assertThat(student.getMatriculationNumber()).isEqualTo("M-2030-001");
        assertThat(jdbc.queryForObject("SELECT status FROM application WHERE id = 1", String.class))
                .isEqualTo("ENROLLED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM application_status_change WHERE application_id=1 AND to_status='ENROLLED'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT study_program_name FROM doctoral_student_full WHERE application_id=1", String.class))
                .isEqualTo("Informatika");
    }

    @Test
    void database_rejects_a_dossier_before_enrollment_and_duplicate_matriculation_numbers() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO doctoral_student (application_id, matriculation_number) VALUES (1, 'M-1')"))
                .isInstanceOf(DataIntegrityViolationException.class);

        service.generateContract(1L, "ana", null);
        service.sign(1L, ActorRole.CANDIDATE, "ana");
        service.sign(1L, ActorRole.COORDINATOR, "coordinator");
        service.sign(1L, ActorRole.ADMIN_OFFICE, "dean-office");
        service.enroll(1L, "ana", "M-2030-001");

        jdbc.update("DELETE FROM application WHERE id = 2");
        jdbc.update("""
                INSERT INTO application (id,candidate_id,call_study_program_id,application_code,status,submitted_at,proposed_mentor_id)
                VALUES (2,2,1,'INF-0002','FINAL_ACCEPTED',now(),1)
                """);
        jdbc.update("INSERT INTO mentor_consent (application_id,mentor_id,stage,granted) VALUES (2,1,'FINAL',TRUE)");
        service.generateContract(2L, "bojan", null);
        service.sign(2L, ActorRole.CANDIDATE, "bojan");
        service.sign(2L, ActorRole.COORDINATOR, "coordinator");
        service.sign(2L, ActorRole.ADMIN_OFFICE, "dean-office");
        service.enroll(2L, "bojan", "M-2030-002");

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE doctoral_student SET matriculation_number = 'M-2030-001' WHERE application_id = 2"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
