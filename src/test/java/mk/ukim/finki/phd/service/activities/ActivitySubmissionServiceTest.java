package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.activities.ActivitySubmissionDocument;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A42.2: a student's Art. 42 submissions through the real guards. Марко (student 1)
 * and Бојан (student 2) are enrolled in INF; КОНФ-1 is open, with a deadline in 2098.
 */
@SpringBootTest
@Testcontainers
class ActivitySubmissionServiceTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) throws Exception {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
        String dir = Files.createTempDirectory("activity-docs").toString();
        r.add("phd.documents.dir", () -> dir);
    }

    @Autowired ActivitySubmissionService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    static final long MARKO = 1L, BOJAN = 2L;
    long konf1;
    long submission;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE activity_submission_document, activity_submission_status_change, activity_submission,
                     activity_event_status_change, activity_event, doctoral_student, application_status_change,
                     application, app_user_study_program, app_user, candidate, call_study_program, call,
                     study_program RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1, 'INF', 'Информатика', 'Informatics', 3, 180);
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, active)
            VALUES (10, 'koordinator', 'x', 'Координатор', 'k@e.mk', 'COORDINATOR', TRUE);
            INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by) VALUES (10, 1, 'test');
            """);
        // Enrolled earlier: the admission gates are not under test.
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.execute("""
            INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on, submission_deadline,
                              preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
            VALUES (1, '2097/2098', 'Конкурс', 'Call', 'DRAFT', DATE '2097-10-01', TIMESTAMPTZ '2097-04-30 21:59Z',
                    TIMESTAMPTZ '2097-05-15 10:00Z', TIMESTAMPTZ '2097-05-25 21:59Z', TIMESTAMPTZ '2097-06-10 10:00Z',
                    TIMESTAMPTZ '2097-09-15 21:59Z');
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1, 1, 1, 10, 60000, 300, 360, 8.00, 'B2');
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1, 'Марко', 'Николов', 'm@e.mk', DATE '1997-09-03', 'MK', 'NATIONAL_ID', '1'),
                   (2, 'Бојан', 'Петров', 'b@e.mk', DATE '1997-01-01', 'MK', 'NATIONAL_ID', '2');
            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
            VALUES (1, 1, 1, 'INF-1', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00Z'),
                   (2, 2, 1, 'INF-2', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00Z');
            INSERT INTO doctoral_student (id, application_id, matriculation_number, current_semester) VALUES (1, 1, 'M-1', 2), (2, 2, 'M-2', 2);
            """);
        });
        jdbc.execute("""
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, candidate_id, active)
            VALUES (1, 'student', 'x', 'Марко', 'm@e.mk', 'CANDIDATE', 1, TRUE),
                   (2, 'bojan', 'x', 'Бојан', 'b@e.mk', 'CANDIDATE', 2, TRUE);
            """);
        konf1 = openKonf1("2098/2099");
        submission = jdbc.queryForObject("""
            INSERT INTO activity_submission (doctoral_student_id, event_id, title) VALUES (?, ?, 'Преглед на литературата')
            RETURNING id""", Long.class, MARKO, konf1);
    }

    private long openKonf1(String academicYear) {
        long event = jdbc.queryForObject("""
            INSERT INTO activity_event (definition_id, academic_year, submission_deadline)
            SELECT id, ?, TIMESTAMPTZ '2098-03-01 22:59Z' FROM activity_definition WHERE code = 'КОНФ-1'
            RETURNING id""", Long.class, academicYear);
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL app.actor_role = 'COORDINATOR'");
            jdbc.execute("SET LOCAL app.actor_user = 'koordinator'");
            jdbc.update("UPDATE activity_event SET status = 'OPEN' WHERE id = ?", event);
        });
        return event;
    }

    private static MockMultipartFile pdf(String name) {
        return new MockMultipartFile("file", name, "application/pdf", "%PDF-1.4".getBytes());
    }

    // ---- A42.2c: versioned uploads ---------------------------------------------

    @Test
    void every_upload_is_a_new_version_and_the_old_one_stays_readable() throws Exception {
        service.upload(submission, "O11_GK", pdf("o11.pdf"), ActorRole.CANDIDATE, "student");
        service.upload(submission, "O11_GK", pdf("o11-corrected.pdf"), ActorRole.CANDIDATE, "student");

        var docs = service.documents(submission, ActorRole.CANDIDATE, "student");
        assertThat(docs).extracting(ActivitySubmissionDocument::getVersion).containsExactly((short) 2, (short) 1);
        assertThat(docs).extracting(ActivitySubmissionDocument::getFileName).containsExactly("o11-corrected.pdf", "o11.pdf");
        try (var in = service.download(docs.get(1).getId(), ActorRole.CANDIDATE, "student").content()) {
            assertThat(new String(in.readAllBytes())).isEqualTo("%PDF-1.4");
        }
    }

    @Test
    void another_student_neither_uploads_nor_reads() {
        assertThatThrownBy(() -> service.upload(submission, "O11_GK", pdf("x.pdf"), ActorRole.CANDIDATE, "bojan"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.documents(submission, ActorRole.CANDIDATE, "bojan"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void the_organiser_reads_but_does_not_upload() {
        service.upload(submission, "O11_GK", pdf("o11.pdf"), ActorRole.CANDIDATE, "student");
        assertThat(service.documents(submission, ActorRole.COORDINATOR, "koordinator")).hasSize(1);
        assertThatThrownBy(() -> service.upload(submission, "O11_GK", pdf("x.pdf"), ActorRole.COORDINATOR, "koordinator"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void a_format_that_is_not_allowed_is_refused_by_the_database() {
        var exe = new MockMultipartFile("file", "x.exe", "application/x-msdownload", new byte[]{1});
        assertThatThrownBy(() -> service.upload(submission, "O11_GK", exe, ActorRole.CANDIDATE, "student"))
                .hasStackTraceContaining("activity_document_format_fk");
    }

    // ---- A42.2e: intake --------------------------------------------------------------

    private void submitAs(long id, String user) {
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL app.actor_role = 'CANDIDATE'");
            jdbc.execute("SET LOCAL app.actor_user = '" + user + "'");
            jdbc.update("UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = ?", id);
        });
    }

    private String status(long id) {
        return jdbc.queryForObject("SELECT status FROM activity_submission WHERE id = ?", String.class, id);
    }

    @Test
    void the_organiser_returns_with_a_reason_the_student_can_read() {
        submitAs(submission, "student");
        assertThatThrownBy(() -> service.returnToStudent(submission, " ", ActorRole.COORDINATOR, "koordinator"))
                .hasMessage("activities.error.reasonRequired");

        service.returnToStudent(submission, "Недостасува потпис.", ActorRole.COORDINATOR, "koordinator");

        assertThat(status(submission)).isEqualTo("RETURNED");
        assertThat(jdbc.queryForObject("""
                SELECT note FROM activity_submission_status_change WHERE submission_id = ? AND to_status = 'RETURNED'
                """, String.class, submission)).isEqualTo("Недостасува потпис.");
    }

    /** A42.8e: in the return's transaction, so a refused return tells no one. */
    @Test
    void a_return_tells_the_student_why_and_a_refused_one_tells_no_one() {
        assertThatThrownBy(() -> service.returnToStudent(submission, "Сè уште е нацрт.", ActorRole.COORDINATOR, "koordinator"))
                .isInstanceOf(TransitionNotAllowedException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification_outbox", Long.class)).isZero();

        submitAs(submission, "student");
        service.returnToStudent(submission, " Недостасува потпис. ", ActorRole.COORDINATOR, "koordinator");

        assertThat(jdbc.queryForMap("""
                SELECT u.username, o.template, o.source_type, o.source_id, o.params->>'reason' AS reason,
                       o.params->>'kind' AS kind, o.params->>'academicYear' AS year
                  FROM notification_outbox o JOIN app_user u ON u.id = o.recipient_user_id
                """)).containsEntry("username", "student").containsEntry("template", "submission-returned")
                .containsEntry("source_type", "activity_submission").containsEntry("source_id", submission)
                .containsEntry("reason", "Недостасува потпис.").containsEntry("kind", "CONFERENCE")
                .containsEntry("year", "2098/2099");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM in_app_notice", Long.class)).isEqualTo(1);
    }

    @Test
    void accepted_conference_talks_form_the_agenda_and_can_be_reordered() {
        long bojans = jdbc.queryForObject("""
            INSERT INTO activity_submission (doctoral_student_id, event_id, title) VALUES (?, ?, 'Бојан')
            RETURNING id""", Long.class, BOJAN, konf1);
        submitAs(submission, "student");
        submitAs(bojans, "bojan");

        service.accept(submission, ActorRole.COORDINATOR, "koordinator");
        service.accept(bojans, ActorRole.COORDINATOR, "koordinator");
        assertThat(service.intake(konf1, ActorRole.COORDINATOR, "koordinator").rows())
                .extracting(r -> r.submission().getId()).containsExactly(submission, bojans);

        service.moveOnAgenda(bojans, true, ActorRole.COORDINATOR, "koordinator");
        assertThat(service.intake(konf1, ActorRole.COORDINATOR, "koordinator").rows())
                .extracting(r -> r.submission().getId()).containsExactly(bojans, submission);
    }

    // ---- A42.2d: the student's own screen ------------------------------------------

    @Test
    void the_student_sees_five_obligations_and_applies_to_the_open_one() {
        jdbc.update("DELETE FROM activity_submission WHERE id = ?", submission);

        var mine = service.forStudent("student").orElseThrow();
        assertThat(mine.obligations()).extracting(o -> o.definition().getCode())
                .containsExactly("КОНФ-1", "СЕМ-1", "КОНФ-2", "СЕМ-2", "КОНФ-3");
        assertThat(mine.obligations().get(0).openEvents()).extracting(e -> e.getId()).containsExactly(konf1);
        assertThat(mine.ectsEarned()).isZero();

        Long id = service.startDraft(konf1, "Преглед на литературата", "student");
        service.upload(id, "O11_GK", pdf("o11.pdf"), ActorRole.CANDIDATE, "student");
        service.submit(id, "student");

        assertThat(status(id)).isEqualTo("SUBMITTED");
        assertThat(service.forStudent("student").orElseThrow().obligations().get(0).current().getId()).isEqualTo(id);
    }

    @Test
    void a_returned_application_is_corrected_resubmitted_and_shows_its_reason() {
        service.submit(submission, "student");
        service.returnToStudent(submission, "Недостасува О11-ГК.", ActorRole.COORDINATOR, "koordinator");

        var view = service.view(submission, "student");
        assertThat(view.editable()).isTrue();
        assertThat(view.returnReason()).isEqualTo("Недостасува О11-ГК.");
        assertThat(view.nextStatuses()).contains("SUBMITTED", "WITHDRAWN");

        service.upload(submission, "O11_GK", pdf("o11.pdf"), ActorRole.CANDIDATE, "student");
        service.saveDraft(submission, "Преглед (корегиран)", null, null, "student");
        service.submit(submission, "student");
        assertThat(status(submission)).isEqualTo("SUBMITTED");
    }

    @Test
    void withdrawing_frees_the_obligation_for_a_new_application() {
        service.withdraw(submission, "student");
        assertThat(status(submission)).isEqualTo("WITHDRAWN");
        Long again = service.startDraft(konf1, "Втор обид", "student");
        assertThat(again).isNotEqualTo(submission);
    }

    @Test
    void only_one_event_can_take_the_obligation_when_submissions_overlap() {
        long anotherEvent = openKonf1("2099/2100");
        long secondDraft = service.startDraft(anotherEvent, "Втор термин", "student");
        var competing = new TransactionTemplate(txManager);
        competing.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        var first = new TransactionTemplate(txManager);
        first.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        // Keep the competing transaction's snapshot from before the first submit commits.
        // An EXISTS check on that snapshot still sees a draft. The unique index sees the conflict.
        assertThatThrownBy(() -> competing.executeWithoutResult(tx -> {
            assertThat(status(submission)).isEqualTo("DRAFT");
            first.executeWithoutResult(other -> service.submit(submission, "student"));
            service.submit(secondDraft, "student");
        }))
                .isInstanceOf(TransitionNotAllowedException.class)
                .hasStackTraceContaining("activity_submission_one_obligation_uq");

        assertThat(status(submission)).isEqualTo("SUBMITTED");
        assertThat(status(secondDraft)).isEqualTo("DRAFT");
        service.withdraw(submission, "student");
        service.submit(secondDraft, "student");
        assertThat(status(secondDraft)).isEqualTo("SUBMITTED");
    }

    @Test
    void someone_without_a_dossier_has_no_obligations_and_cannot_touch_one() {
        jdbc.update("""
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (3, 'Ана', 'С', 'a@e.mk', DATE '1998-04-12', 'MK', 'NATIONAL_ID', '3')""");
        jdbc.update("""
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, candidate_id, active)
            VALUES (3, 'ana', 'x', 'Ана', 'a@e.mk', 'CANDIDATE', 3, TRUE)""");
        assertThat(service.forStudent("ana")).isEmpty();
        assertThatThrownBy(() -> service.view(submission, "ana")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.submit(submission, "bojan")).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void for_a_later_conference_the_reviewed_seminar_paper_is_preselected() {
        long sem1 = jdbc.queryForObject("""
            INSERT INTO activity_event (definition_id, academic_year)
            SELECT id, '2097/2098' FROM activity_definition WHERE code = 'СЕМ-1' RETURNING id""", Long.class);
        long konf2 = jdbc.queryForObject("""
            INSERT INTO activity_event (definition_id, academic_year, submission_deadline)
            SELECT id, '2098/2099', TIMESTAMPTZ '2098-03-01 22:59Z' FROM activity_definition WHERE code = 'КОНФ-2'
            RETURNING id""", Long.class);
        // The review is the commission's (A42.4): the reviewed paper is placed directly.
        long paper = new TransactionTemplate(txManager).execute(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            return jdbc.queryForObject("""
                INSERT INTO activity_submission (doctoral_student_id, event_id, definition_id, title, page_count, status)
                SELECT 1, id, definition_id, 'Семинарски труд', 8, 'REVIEWED' FROM activity_event WHERE id = ?
                RETURNING id""", Long.class, sem1);
        });

        Long id = service.startDraft(konf2, "Презентација на семинарскиот труд", "student");

        assertThat(jdbc.queryForObject("SELECT prerequisite_submission_id FROM activity_submission WHERE id = ?",
                Long.class, id)).isEqualTo(paper);
        assertThat(service.view(id, "student").prerequisiteOptions()).extracting(s -> s.getId()).containsExactly(paper);
    }

    // ---- A42.2f: О12 -----------------------------------------------------------------

    private void stepKonf1(String to) {
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL app.actor_role = 'COORDINATOR'");
            jdbc.execute("SET LOCAL app.actor_user = 'koordinator'");
            jdbc.update("UPDATE activity_event SET status = ? WHERE id = ?", to, konf1);
        });
    }

    private void mentorOfMarko() {
        long mentor = jdbc.queryForObject("""
            WITH p AS (INSERT INTO professor (first_name, last_name, title) VALUES ('О12', 'Ментор', 'д-р') RETURNING id)
            INSERT INTO mentor (professor_id) SELECT id FROM p RETURNING id""", Long.class);
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.update("UPDATE application SET proposed_mentor_id = ? WHERE id = 1", mentor);
        });
    }

    @Test
    void the_o12_lists_the_accepted_in_agenda_order_and_counts_the_unchecked() {
        mentorOfMarko();
        long bojans = service.startDraft(konf1, "Втор труд", "bojan");
        service.submit(submission, "student");
        service.submit(bojans, "bojan");
        service.accept(submission, ActorRole.COORDINATOR, "koordinator");
        stepKonf1("CLOSED");

        var before = service.o12(konf1, ActorRole.COORDINATOR, "koordinator");
        assertThat(before.students()).containsExactly(new ActivitySubmissionService.RegisteredStudent(
                "Марко Николов", "M-1", "INF", "д-р О12 Ментор", "Преглед на литературата"));
        assertThat(before.unchecked()).isEqualTo(1);

        service.accept(bojans, ActorRole.COORDINATOR, "koordinator");
        service.moveOnAgenda(bojans, true, ActorRole.COORDINATOR, "koordinator");
        var after = service.o12(konf1, ActorRole.COORDINATOR, "koordinator");
        assertThat(after.students()).extracting(r -> r.matriculationNumber()).containsExactly("M-2", "M-1");
        assertThat(after.students().get(0).mentor()).isNull();
        assertThat(after.unchecked()).isZero();
    }

    @Test
    void returned_and_withdrawn_applications_are_not_on_the_o12() {
        long bojans = service.startDraft(konf1, "Втор труд", "bojan");
        service.submit(submission, "student");
        service.submit(bojans, "bojan");
        service.returnToStudent(submission, "Недостасува О11-ГК.", ActorRole.COORDINATOR, "koordinator");
        service.accept(bojans, ActorRole.COORDINATOR, "koordinator");
        service.withdraw(bojans, "bojan");
        stepKonf1("CLOSED");

        var list = service.o12(konf1, ActorRole.COORDINATOR, "koordinator");
        assertThat(list.students()).isEmpty();
        assertThat(list.unchecked()).isZero();
    }

    @Test
    void there_is_no_o12_before_the_deadline_for_a_seminar_or_for_another_programme() {
        assertThatThrownBy(() -> service.o12(konf1, ActorRole.COORDINATOR, "koordinator"))
                .isInstanceOf(IllegalStateException.class);
        stepKonf1("CLOSED");
        assertThatThrownBy(() -> service.o12(konf1, ActorRole.COORDINATOR, "drug"))
                .isInstanceOf(AccessDeniedException.class);
        long seminar = jdbc.queryForObject("""
            INSERT INTO activity_event (definition_id, academic_year)
            SELECT id, '2098/2099' FROM activity_definition WHERE code = 'СЕМ-1' RETURNING id""", Long.class);
        assertThatThrownBy(() -> service.o12(seminar, ActorRole.COORDINATOR, "koordinator"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
