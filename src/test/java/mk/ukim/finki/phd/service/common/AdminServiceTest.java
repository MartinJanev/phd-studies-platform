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
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria,
                              organizer_unit_en, selection_criteria_en)
            VALUES (1,'2030/2031','Call 1','Call 1','ACTIVE',DATE '2030-03-01',DATE '2030-10-01',
                    TIMESTAMPTZ '2030-04-30 21:59Z',TIMESTAMPTZ '2030-05-15 10:00Z',
                    TIMESTAMPTZ '2030-05-25 21:59Z',TIMESTAMPTZ '2030-06-10 10:00Z',
                    TIMESTAMPTZ '2030-09-15 21:59Z','FINKI','Selection criteria',
                    'FCSE','Selection criteria'),
                   (2,'2031/2032','Call','Call','PUBLISHED',DATE '2031-03-01',DATE '2031-10-01',
                    TIMESTAMPTZ '2031-04-30 21:59Z',TIMESTAMPTZ '2031-05-15 10:00Z',
                    TIMESTAMPTZ '2031-05-25 21:59Z',TIMESTAMPTZ '2031-06-10 10:00Z',
                    TIMESTAMPTZ '2031-09-15 21:59Z','FINKI','Selection criteria',
                    'FCSE','Selection criteria');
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

    // ---- TX.6: correcting a конкурс ------------------------------------------
    // The seeded конкурс 2 is PUBLISHED — the case the coordinator's own screen refuses.

    private static final long CALL = 2L;

    private static AdminService.CallText seededText() {
        return new AdminService.CallText("Call", "Call", "FINKI", "Selection criteria", null);
    }

    private java.util.List<java.util.Map<String, Object>> corrections() {
        return jdbc.queryForList("""
                SELECT field, old_value, new_value, call_status, actor_user
                  FROM call_correction WHERE call_id = ? ORDER BY id""", CALL);
    }

    @Test
    void a_published_call_can_be_corrected_and_each_changed_field_is_recorded() {
        admin.correctCall(CALL, new AdminService.CallText("Конкурс 2031/2032", "Call", "FINKI",
                "Просек 60%, интерес 40%.", null), "admin");

        assertThat(jdbc.queryForMap("SELECT name, name_en, organizer_unit, selection_criteria FROM call WHERE id = ?", CALL))
                .containsEntry("name", "Конкурс 2031/2032")
                .containsEntry("name_en", "Call")
                .containsEntry("organizer_unit", "FINKI")
                .containsEntry("selection_criteria", "Просек 60%, интерес 40%.");

        // two fields changed, so two rows: the superseded text is kept, and the override names
        // who made it and that the конкурс was already published at the time
        assertThat(corrections()).hasSize(2);
        assertThat(corrections().get(0))
                .containsEntry("field", "name")
                .containsEntry("old_value", "Call")
                .containsEntry("new_value", "Конкурс 2031/2032")
                .containsEntry("call_status", "PUBLISHED")
                .containsEntry("actor_user", "admin");
        assertThat(corrections().get(1))
                .containsEntry("field", "selectionCriteria")
                .containsEntry("old_value", "Selection criteria")
                .containsEntry("new_value", "Просек 60%, интерес 40%.");
    }

    @Test
    void saving_without_changing_anything_records_nothing() {
        admin.correctCall(CALL, seededText(), "admin");

        assertThat(corrections()).isEmpty();
    }

    @Test
    void an_optional_field_can_be_filled_in_and_cleared_again() {
        // A published конкурс: the Macedonian text comes with its English (V52, TX.19).
        admin.correctCall(CALL, new AdminService.CallText("Call", "Call", "FINKI", "Selection criteria",
                "  Пријавите се поднесуваат електронски.  ", null, null, "Applications are filed online."), "admin");
        admin.correctCall(CALL, new AdminService.CallText("Call", "Call", "FINKI", "Selection criteria",
                null, null, null, ""), "admin");

        assertThat(corrections()).extracting(r -> r.get("field"))
                .containsExactly("otherElements", "otherElementsEn", "otherElements", "otherElementsEn");
        assertThat(corrections().get(0)).containsEntry("old_value", null)
                .containsEntry("new_value", "Пријавите се поднесуваат електронски.");
        assertThat(corrections().get(1)).containsEntry("new_value", "Applications are filed online.");
        assertThat(corrections().get(2)).containsEntry("old_value", "Пријавите се поднесуваат електронски.")
                .containsEntry("new_value", null);
        assertThat(corrections().get(3)).containsEntry("new_value", null);
    }

    /** TX.19: past DRAFT, a Macedonian text without its English is refused, in words. */
    @Test
    void a_published_call_cannot_gain_a_text_without_its_english_version() {
        assertThatThrownBy(() -> admin.correctCall(CALL, new AdminService.CallText("Call", "Call", "FINKI",
                "Selection criteria", "Друго."), "admin"))
                .hasMessage("admin.calls.error.englishMissing");
        assertThatThrownBy(() -> admin.correctCall(CALL, new AdminService.CallText("Call", "Call", "FINKI",
                "Selection criteria", null, null, "", null), "admin"))
                .hasMessage("admin.calls.error.englishMissing");

        assertThat(corrections()).isEmpty();
    }

    @Test
    void the_english_version_is_corrected_and_recorded_like_any_other_field() {
        admin.correctCall(CALL, new AdminService.CallText("Call", "Call", "FINKI", "Selection criteria",
                null, "FCSE, UKIM", null, null), "admin");

        assertThat(jdbc.queryForObject("SELECT organizer_unit_en FROM call WHERE id = ?", String.class, CALL))
                .isEqualTo("FCSE, UKIM");
        assertThat(corrections()).singleElement()
                .satisfies(r -> assertThat(r).containsEntry("field", "organizerUnitEn")
                        .containsEntry("old_value", "FCSE").containsEntry("new_value", "FCSE, UKIM"));
    }

    @Test
    void a_blank_english_name_falls_back_to_the_name_as_it_does_on_creation() {
        admin.correctCall(CALL, new AdminService.CallText("Конкурс", " ", "FINKI", "Selection criteria", null), "admin");

        assertThat(jdbc.queryForObject("SELECT name_en FROM call WHERE id = ?", String.class, CALL))
                .isEqualTo("Конкурс");
    }

    /** V15: the criteria candidates are ranked against are required from publication onward. */
    @Test
    void a_published_call_cannot_be_left_without_selection_criteria_and_nothing_is_recorded() {
        assertThatThrownBy(() -> admin.correctCall(CALL,
                new AdminService.CallText("Renamed", "Renamed", "FINKI", "  ", null), "admin"))
                .hasMessageContaining("call_selection_criteria_required_ck");

        // the whole correction rolled back: neither the rename nor its audit row survived
        assertThat(jdbc.queryForObject("SELECT name FROM call WHERE id = ?", String.class, CALL)).isEqualTo("Call");
        assertThat(corrections()).isEmpty();
    }

    @Test
    void a_blank_name_or_organizer_is_refused_with_a_message_key() {
        assertThatThrownBy(() -> admin.correctCall(CALL,
                new AdminService.CallText("   ", "Call", "FINKI", "Selection criteria", null), "admin"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("admin.calls.error.required");
        assertThatThrownBy(() -> admin.correctCall(CALL,
                new AdminService.CallText("Call", "Call", "", "Selection criteria", null), "admin"))
                .hasMessage("admin.calls.error.required");

        assertThat(corrections()).isEmpty();
    }

    /** A correction is text only: the рокови, the year and the status are not its to move. */
    @Test
    void correcting_a_call_leaves_its_deadlines_year_and_status_alone() {
        String before = jdbc.queryForObject("""
                SELECT concat_ws('|', academic_year, status, published_on, teaching_starts_on, submission_deadline,
                                 preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
                  FROM call WHERE id = ?""", String.class, CALL);

        admin.correctCall(CALL, new AdminService.CallText("Конкурс", "Call", "ФИНКИ", "Критериуми.", "Друго.",
                "FCSE", "Criteria.", "Other."), "admin");

        assertThat(jdbc.queryForObject("""
                SELECT concat_ws('|', academic_year, status, published_on, teaching_starts_on, submission_deadline,
                                 preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
                  FROM call WHERE id = ?""", String.class, CALL)).isEqualTo(before);
    }

    @Test
    void the_recorded_corrections_are_listed_newest_first_with_their_call() {
        admin.correctCall(CALL, new AdminService.CallText("First", "Call", "FINKI", "Selection criteria", null), "admin");
        admin.correctCall(CALL, new AdminService.CallText("Second", "Call", "FINKI", "Selection criteria", null), "admin");

        var listed = admin.callCorrections();

        assertThat(listed).extracting(c -> c.getNewValue()).containsExactly("Second", "First");
        // readable outside a transaction, which is how the template reads it (open-in-view is off)
        assertThat(listed.get(0).getCall().getAcademicYear()).isEqualTo("2031/2032");
        assertThat(listed.get(0).getCallStatus()).isEqualTo("PUBLISHED");
    }

    @Test
    void the_audit_table_refuses_a_row_that_changes_nothing_or_names_no_call() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO call_correction (call_id, field, old_value, new_value, call_status, actor_user)
                VALUES (2, 'name', 'same', 'same', 'PUBLISHED', 'admin')"""))
                .hasMessageContaining("call_correction_changed_ck");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO call_correction (call_id, field, old_value, new_value, call_status, actor_user)
                VALUES (999, 'name', 'old', 'new', 'PUBLISHED', 'admin')"""))
                .hasMessageContaining("call_correction_call_fk");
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
