package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The administrative tools, against real PostgreSQL. Not {@code @Transactional}, for the
 * reason {@link ApplicationTransitionServiceTest} gives.
 */
@SpringBootTest
@Testcontainers
class AdminServiceTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    static final Path UPLOADS;
    static {
        try {
            UPLOADS = Files.createTempDirectory("phd-admin-test");
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
        r.add("phd.documents.dir", UPLOADS::toString);
    }

    @Autowired AdminService admin;
    @Autowired DocumentStorage storage;
    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbc;

    private static final long ON_PUBLISHED_LIST = 1L;
    private static final long SUBMITTED = 2L;

    @BeforeEach
    void seed() throws IOException {
        jdbc.execute("""
            TRUNCATE application_status_change, application_document, admission_list_entry, admission_list,
                     application, candidate, call_study_program, call, study_program RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Informatika','Informatics',3,180);
            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (1,'2030/2031','Call','Call','ACTIVE',DATE '2030-03-01',DATE '2030-10-01',
                    TIMESTAMPTZ '2030-04-30 21:59Z',TIMESTAMPTZ '2030-05-15 10:00Z',
                    TIMESTAMPTZ '2030-05-25 21:59Z',TIMESTAMPTZ '2030-06-10 10:00Z',
                    TIMESTAMPTZ '2030-09-15 21:59Z','FINKI','Selection criteria'),
                   (2,'2031/2032','Call 2','Call 2','PUBLISHED',DATE '2031-03-01',DATE '2031-10-01',
                    TIMESTAMPTZ '2031-04-30 21:59Z',TIMESTAMPTZ '2031-05-15 10:00Z',
                    TIMESTAMPTZ '2031-05-25 21:59Z',TIMESTAMPTZ '2031-06-10 10:00Z',
                    TIMESTAMPTZ '2031-09-15 21:59Z','FINKI','Selection criteria');
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2'),
                   (2,2,1,10,60000,300,360,8.00,'B2');
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ana','A','ana@example.mk',DATE '1998-04-12','MK','NATIONAL_ID','120'),
                   (2,'Bojan','B','bojan@example.mk',DATE '1997-01-01','MK','NATIONAL_ID','130');
            -- seeded directly at their statuses (the V2 guard governs UPDATEs, not inserts)
            INSERT INTO application (id,candidate_id,call_study_program_id,application_code,status,submitted_at)
            VALUES (1,1,1,'INF-0001','PRELIMINARY_REJECTED',now());
            -- V7: an entry of a published list is immutable (Art. 29(3)), so application 1
            -- cannot be deleted. The list needs a closed конкурс (V40), and application 2 an
            -- open one, so 2 belongs to the next year's конкурс.
            UPDATE call SET status = 'CLOSED' WHERE id = 1;
            INSERT INTO admission_list (id, call_study_program_id, list_type) VALUES (1,1,'PRELIMINARY_REJECTED');
            INSERT INTO admission_list_entry (admission_list_id, application_id) VALUES (1,1);
            UPDATE admission_list SET published = TRUE, published_at = now(), published_by = 'sovet' WHERE id = 1;
            INSERT INTO application (id,candidate_id,call_study_program_id,application_code,status,submitted_at)
            VALUES (2,2,2,'INF-0002','SUBMITTED',now());
            """);
    }

    /** A stored file plus its metadata row, the way an upload leaves them. */
    private Path attachFile(long applicationId) throws IOException {
        Path file = Files.createTempFile(UPLOADS, "doc", ".pdf");
        jdbc.update("""
            INSERT INTO application_document (application_id, document_type_code, file_name, content_type, storage_ref)
            VALUES (?, 'CV', 'cv.pdf', 'application/pdf', ?)
            """, applicationId, file.getFileName().toString());
        return file;
    }

    @Test
    void a_delete_the_database_refuses_leaves_the_stored_files_in_place() throws IOException {
        Path file = attachFile(ON_PUBLISHED_LIST);

        assertThatThrownBy(() -> admin.deleteApplication(ON_PUBLISHED_LIST));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM application WHERE id = ?", Integer.class, ON_PUBLISHED_LIST))
                .isEqualTo(1);
        assertThat(file).as("the row survived, so its file must too").exists();
    }

    @Test
    void a_delete_that_commits_removes_the_stored_files() throws IOException {
        Path file = attachFile(SUBMITTED);

        admin.deleteApplication(SUBMITTED);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM application WHERE id = ?", Integer.class, SUBMITTED))
                .isZero();
        assertThat(file).doesNotExist();
    }

    /**
     * The other half of the storage following the transaction: bytes written by a
     * transaction that rolls back have no row pointing at them, so they must go too.
     * Tested here because this class owns a scratch upload directory.
     */
    @Test
    void a_file_stored_in_a_transaction_that_rolls_back_is_removed() {
        String[] ref = new String[1];
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            ref[0] = storage.store(new MockMultipartFile("file", "cv.pdf", "application/pdf", new byte[]{1}));
            tx.setRollbackOnly();
        });

        assertThat(UPLOADS.resolve(ref[0])).doesNotExist();
    }

    /** Art. 26(3): the шифра is write-once, so a submitted application cannot become a DRAFT again. */
    @Test
    void forcing_an_application_back_to_draft_is_refused_up_front() {
        assertThatThrownBy(() -> admin.forceStatus(SUBMITTED, ApplicationStatus.DRAFT, "admin", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("DRAFT");

        assertThat(jdbc.queryForObject("SELECT status FROM application WHERE id = ?", String.class, SUBMITTED))
                .isEqualTo("SUBMITTED");
    }

    /** A candidate on the конечна листа's rejected side, on the open конкурс (csp 2). */
    private void finallyRejected(long applicationId) {
        jdbc.update("""
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (3, 'Vera', 'V', 'vera@example.mk', DATE '1996-02-11', 'MK', 'NATIONAL_ID', '140')
            """);
        jdbc.update("""
            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
            VALUES (?, 3, 2, 'INF-0003', 'FINAL_REJECTED', now())
            """, applicationId);
    }

    @Test
    void leaving_a_final_decision_needs_a_written_reason() {
        // Art. 28(3) and 29(3): the appeal decision and the конечна листа are final. The
        // administrator may still correct one, but not silently (RC.21).
        finallyRejected(3L);

        assertThatThrownBy(() -> admin.forceStatus(3L, ApplicationStatus.PRELIMINARY_REJECTED, "admin", null))
                .hasMessage("admin.error.reasonRequired");
        assertThatThrownBy(() -> admin.forceStatus(3L, ApplicationStatus.PRELIMINARY_REJECTED, "admin", "too short"))
                .hasMessage("admin.error.reasonRequired");

        // application_final_override_reason_tg: the database refuses it too
        assertThatThrownBy(() -> new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL app.actor_role = 'SYSTEM_ADMIN'");
            jdbc.execute("SET LOCAL app.actor_user = 'admin'");
            jdbc.update("UPDATE application SET status = 'PRELIMINARY_REJECTED' WHERE id = 3");
        })).hasStackTraceContaining("чл. 29");

        admin.forceStatus(3L, ApplicationStatus.PRELIMINARY_REJECTED, "admin",
                "Решение на советот бр. 12: повторно бодирање по судска одлука");
        assertThat(jdbc.queryForObject("SELECT status FROM application WHERE id = 3", String.class))
                .isEqualTo("PRELIMINARY_REJECTED");
    }
}
