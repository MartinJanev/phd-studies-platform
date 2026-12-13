package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.CommissionStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A42.3: commissions through the real guards (V77). Марко is enrolled in INF with mentor Ана;
 * his СЕМ-1 paper and КОНФ-1 talk are accepted. Борис and Вера are other mentors, Стручен the
 * school's representative.
 */
@SpringBootTest
@Testcontainers
class CommissionServiceTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) throws Exception {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
        String dir = Files.createTempDirectory("commission-docs").toString();
        r.add("phd.documents.dir", () -> dir);
    }

    @Autowired CommissionService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    static final long ANA = 20, BORIS = 21, VERA = 22, KOORD = 10, STRUCEN = 30;
    long seminar;
    long conference;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE commission_status_change, commission_member, commission,
                     activity_submission_document, activity_submission_status_change, activity_submission,
                     activity_event_status_change, activity_event, doctoral_student, application_status_change,
                     application, app_user_study_program, app_user, candidate, call_study_program, call,
                     study_program, mentor, professor RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1, 'INF', 'Информатика', 'Informatics', 3, 180);
            INSERT INTO professor (id, first_name, last_name, email, title) VALUES
                (1, 'Ана', 'А', 'a@finki.mk', 'проф. д-р'), (2, 'Борис', 'Б', 'b@finki.mk', 'проф. д-р'),
                (3, 'Вера', 'В', 'v@finki.mk', 'проф. д-р');
            INSERT INTO mentor (id, professor_id) VALUES (1, 1), (2, 2), (3, 3);
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, active) VALUES
                (10, 'koordinator', 'x', 'Координатор', 'k@e.mk', 'COORDINATOR', TRUE),
                (11, 'sovet', 'x', 'Совет', 's@e.mk', 'SP_COUNCIL', TRUE),
                (30, 'strucen', 'x', 'Стручен', 'st@e.mk', 'DOCTORAL_BOARD', TRUE);
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, mentor_id, active) VALUES
                (20, 'ana', 'x', 'Ана А', 'a@e.mk', 'MENTOR', 1, TRUE),
                (21, 'boris', 'x', 'Борис Б', 'b@e.mk', 'MENTOR', 2, TRUE),
                (22, 'vera', 'x', 'Вера В', 'v@e.mk', 'MENTOR', 3, TRUE);
            INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by) VALUES (10, 1, 'test');
            -- Another programme's coordinator; the demo account that may switch roles (V10); a SYSTEM_ADMIN.
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (2, 'SE', 'Софтверско инженерство', 'Software Engineering', 3, 180);
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, active, can_act_as_any_role) VALUES
                (12, 'koord2', 'x', 'Друг координатор', 'k2@e.mk', 'COORDINATOR', TRUE, FALSE),
                (40, 'demo', 'x', 'Демо', 'demo@e.mk', 'ADMIN_OFFICE', TRUE, TRUE),
                (41, 'admin', 'x', 'Администратор', 'adm@e.mk', 'SYSTEM_ADMIN', TRUE, FALSE);
            INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by) VALUES (12, 2, 'test');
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
            VALUES (1, 'Марко', 'Николов', 'm@e.mk', DATE '1997-09-03', 'MK', 'NATIONAL_ID', '1');
            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at,
                                     proposed_mentor_id)
            VALUES (1, 1, 1, 'INF-1', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00Z', 1);
            INSERT INTO doctoral_student (id, application_id, matriculation_number) VALUES (1, 1, 'M-1');
            """);
        });
        jdbc.execute("""
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, candidate_id, active)
            VALUES (1, 'student', 'x', 'Марко', 'm@e.mk', 'CANDIDATE', 1, TRUE);
            """);
        seminar = acceptedSubmission("СЕМ-1", 6);
        conference = acceptedSubmission("КОНФ-1", null);
    }

    /** An open event of the definition, and Марко's submission to it, submitted and accepted. */
    private long acceptedSubmission(String code, Integer pages) {
        long event = jdbc.queryForObject("""
            INSERT INTO activity_event (definition_id, academic_year, submission_deadline)
            SELECT id, '2098/2099', TIMESTAMPTZ '2098-03-01 22:59Z' FROM activity_definition
             WHERE code = ? AND study_program_id = 1
            RETURNING id""", Long.class, code);
        long id = jdbc.queryForObject("""
            INSERT INTO activity_submission (doctoral_student_id, event_id, title, page_count)
            VALUES (1, ?, 'Труд', ?) RETURNING id""", Long.class, event, pages);
        as("COORDINATOR", "koordinator", "UPDATE activity_event SET status = 'OPEN' WHERE id = " + event);
        as("CANDIDATE", "student", "UPDATE activity_submission SET status = 'SUBMITTED' WHERE id = " + id);
        as("COORDINATOR", "koordinator", "UPDATE activity_submission SET status = 'ACCEPTED' WHERE id = " + id);
        return id;
    }

    private void as(String role, String user, String sql) {
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL app.actor_role = '" + role + "'");
            jdbc.execute("SET LOCAL app.actor_user = '" + user + "'");
            jdbc.execute(sql);
        });
    }

    private String submissionStatus(long id) {
        return jdbc.queryForObject("SELECT status FROM activity_submission WHERE id = ?", String.class, id);
    }

    private List<Long> members(long submission) {
        return jdbc.queryForList("""
            SELECT m.app_user_id FROM commission_member m JOIN commission c ON c.id = m.commission_id
             WHERE c.submission_id = ? ORDER BY m.app_user_id""", Long.class, submission);
    }

    private String commissionStatus(long submission) {
        return jdbc.queryForObject("SELECT status FROM commission WHERE submission_id = ?", String.class, submission);
    }

    /** The school names its representative for the conference event, as diagram A.1 has it. */
    private void nameSchoolRepresentative(long submission) {
        long event = jdbc.queryForObject("SELECT event_id FROM activity_submission WHERE id = ?", Long.class, submission);
        as("COORDINATOR", "koordinator", "UPDATE activity_event SET status = 'CLOSED' WHERE id = " + event);
        as("COORDINATOR", "koordinator", "UPDATE activity_event SET status = 'SCHEDULED', held_on = TIMESTAMPTZ "
                + "'2098-04-01 08:00Z', school_representative_id = " + STRUCEN + " WHERE id = " + event);
    }

    // ---- authorization regressions ---------------------------------------------------

    @Test
    void the_role_switching_account_acting_as_mentor_has_no_students_and_composes_nothing() {
        assertThatThrownBy(() -> service.create(seminar, ActorRole.MENTOR, "demo"))
                .isInstanceOf(AccessDeniedException.class);
        service.create(seminar, ActorRole.MENTOR, "ana");
        service.addMember(seminar, ANA, ActorRole.MENTOR, "ana");

        assertThat(service.overview(ActorRole.MENTOR, "demo")).isEmpty();
        assertThatThrownBy(() -> service.view(seminar, ActorRole.MENTOR, "demo"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.addMember(seminar, BORIS, ActorRole.MENTOR, "demo"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.removeMember(seminar, ANA, ActorRole.MENTOR, "demo"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.step(seminar, CommissionStatus.PROPOSED, null, ActorRole.MENTOR, "demo"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(members(seminar)).containsExactly(ANA);
    }

    @Test
    void another_students_mentor_neither_changes_nor_steps_the_commission_even_as_a_member() {
        service.create(seminar, ActorRole.MENTOR, "ana");
        service.addMember(seminar, ANA, ActorRole.MENTOR, "ana");
        service.addMember(seminar, VERA, ActorRole.MENTOR, "ana");

        assertThatThrownBy(() -> service.addMember(seminar, BORIS, ActorRole.MENTOR, "boris"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.removeMember(seminar, VERA, ActorRole.MENTOR, "boris"))
                .isInstanceOf(AccessDeniedException.class);

        service.addMember(seminar, BORIS, ActorRole.MENTOR, "ana");
        assertThat(service.view(seminar, ActorRole.MENTOR, "ana").issues()).as("complete, so only access can refuse")
                .isEmpty();
        assertThatThrownBy(() -> service.step(seminar, CommissionStatus.PROPOSED, null, ActorRole.MENTOR, "boris"))
                .as("sitting on it gives Борис no say over it").isInstanceOf(AccessDeniedException.class);

        assertThat(members(seminar)).containsExactly(ANA, BORIS, VERA);
        assertThat(commissionStatus(seminar)).isEqualTo("DRAFT");
    }

    @Test
    void a_coordinator_of_another_programme_neither_changes_nor_steps_a_conference_commission() {
        assertThatThrownBy(() -> service.create(conference, ActorRole.COORDINATOR, "koord2"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(service.overview(ActorRole.COORDINATOR, "koord2")).isEmpty();

        service.create(conference, ActorRole.COORDINATOR, "koordinator");
        service.addMember(conference, ANA, ActorRole.COORDINATOR, "koordinator");
        service.addMember(conference, KOORD, ActorRole.COORDINATOR, "koordinator");
        assertThatThrownBy(() -> service.addMember(conference, STRUCEN, ActorRole.COORDINATOR, "koord2"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.removeMember(conference, ANA, ActorRole.COORDINATOR, "koord2"))
                .isInstanceOf(AccessDeniedException.class);

        nameSchoolRepresentative(conference);
        service.addMember(conference, STRUCEN, ActorRole.COORDINATOR, "koordinator");
        assertThat(service.view(conference, ActorRole.COORDINATOR, "koordinator").issues()).isEmpty();
        assertThatThrownBy(() -> service.step(conference, CommissionStatus.APPROVED, null, ActorRole.COORDINATOR, "koord2"))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(members(conference)).containsExactly(KOORD, ANA, STRUCEN);
        assertThat(commissionStatus(conference)).isEqualTo("DRAFT");
    }

    /**
     * Pins the existing rule, pending open question #9: SP_COUNCIL is not programme-scoped (V36), so a
     * council account assigned to no programme forms and approves INF's commission. If the council
     * is ever bound to its programme this test is meant to fail and be rewritten, not deleted.
     */
    @Test
    void a_council_account_acts_on_every_programme_until_question_9_is_settled() {
        assertThat(jdbc.queryForObject("SELECT programme_scoped FROM actor_role WHERE code = 'SP_COUNCIL'", Boolean.class))
                .isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app_user_study_program WHERE app_user_id = 11", Integer.class))
                .isZero();

        assertThat(service.overview(ActorRole.SP_COUNCIL, "sovet"))
                .extracting(CommissionService.OverviewRow::submissionId).contains(seminar, conference);
        service.create(seminar, ActorRole.SP_COUNCIL, "sovet");
        for (long member : new long[]{ANA, BORIS, VERA}) {
            service.addMember(seminar, member, ActorRole.SP_COUNCIL, "sovet");
        }
        service.step(seminar, CommissionStatus.PROPOSED, null, ActorRole.SP_COUNCIL, "sovet");
        service.step(seminar, CommissionStatus.APPROVED, null, ActorRole.SP_COUNCIL, "sovet");

        assertThat(commissionStatus(seminar)).isEqualTo("APPROVED");
    }

    @Test
    void neither_a_system_admin_nor_a_role_switching_account_is_offered_or_accepted_as_a_member() {
        service.create(seminar, ActorRole.MENTOR, "ana");
        assertThat(service.view(seminar, ActorRole.MENTOR, "ana").staff())
                .extracting(CommissionService.StaffOption::id).doesNotContain(40L, 41L).contains(BORIS, KOORD);

        assertThatThrownBy(() -> service.addMember(seminar, 41L, ActorRole.MENTOR, "ana"))
                .as("V77 refuses a direct request too").isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> service.addMember(seminar, 40L, ActorRole.MENTOR, "ana"))
                .isInstanceOf(RuntimeException.class);
        assertThat(members(seminar)).isEmpty();
    }

    @Test
    void the_mentor_proposes_the_council_approves_and_the_review_starts() {
        service.create(seminar, ActorRole.MENTOR, "ana");
        for (long member : new long[]{ANA, BORIS, VERA}) {
            service.addMember(seminar, member, ActorRole.MENTOR, "ana");
        }
        CommissionService.View draft = service.view(seminar, ActorRole.MENTOR, "ana");
        assertThat(draft.issues()).isEmpty();
        assertThat(draft.nextStatuses()).containsExactly("PROPOSED");
        assertThat(draft.members()).filteredOn(CommissionService.Member::studentsMentor).hasSize(1);

        service.step(seminar, CommissionStatus.PROPOSED, null, ActorRole.MENTOR, "ana");

        CommissionService.View proposed = service.view(seminar, ActorRole.SP_COUNCIL, "sovet");
        assertThat(proposed.mayCompose()).isFalse();
        assertThat(proposed.nextStatuses()).containsExactly("DRAFT", "APPROVED");
        assertThat(proposed.proposedBy()).isEqualTo("Ана А");
        assertThat(service.view(seminar, ActorRole.MENTOR, "ana").nextStatuses())
                .as("only the council approves (Art. 42(2), RC.1)").isEmpty();

        service.step(seminar, CommissionStatus.APPROVED, null, ActorRole.SP_COUNCIL, "sovet");

        CommissionService.View approved = service.view(seminar, ActorRole.SP_COUNCIL, "sovet");
        assertThat(approved.commissionStatus()).isEqualTo("APPROVED");
        assertThat(approved.approvedBy()).isEqualTo("Совет");
        assertThat(approved.approvedRole()).isEqualTo("SP_COUNCIL");
        assertThat(submissionStatus(seminar)).isEqualTo("UNDER_REVIEW");
    }

    @Test
    void an_incomplete_commission_is_not_proposed_and_the_screen_says_why() {
        service.create(seminar, ActorRole.MENTOR, "ana");
        service.addMember(seminar, BORIS, ActorRole.MENTOR, "ana");
        service.addMember(seminar, VERA, ActorRole.MENTOR, "ana");
        assertThatThrownBy(() -> service.step(seminar, CommissionStatus.PROPOSED, null, ActorRole.MENTOR, "ana"))
                .hasMessage("commission.issue.COUNT");

        service.addMember(seminar, STRUCEN, ActorRole.MENTOR, "ana");
        assertThat(service.view(seminar, ActorRole.MENTOR, "ana").issues()).containsExactly("MENTOR");
        assertThatThrownBy(() -> service.step(seminar, CommissionStatus.PROPOSED, null, ActorRole.MENTOR, "ana"))
                .hasMessage("commission.issue.MENTOR");
    }

    @Test
    void the_council_returns_a_proposal_with_a_reason() {
        service.create(seminar, ActorRole.SP_COUNCIL, "sovet");
        for (long member : new long[]{ANA, BORIS, VERA}) {
            service.addMember(seminar, member, ActorRole.SP_COUNCIL, "sovet");
        }
        service.step(seminar, CommissionStatus.PROPOSED, null, ActorRole.SP_COUNCIL, "sovet");
        assertThatThrownBy(() -> service.step(seminar, CommissionStatus.DRAFT, " ", ActorRole.SP_COUNCIL, "sovet"))
                .hasMessage("commission.error.reasonRequired");

        service.step(seminar, CommissionStatus.DRAFT, "Друг член од потесната област.", ActorRole.SP_COUNCIL, "sovet");

        CommissionService.View back = service.view(seminar, ActorRole.MENTOR, "ana");
        assertThat(back.commissionStatus()).isEqualTo("DRAFT");
        assertThat(back.returnReason()).isEqualTo("Друг член од потесната област.");
        assertThat(back.mayCompose()).isTrue();
    }

    @Test
    void who_sees_and_who_composes_follows_the_rows_and_the_mentorship() {
        assertThatThrownBy(() -> service.create(seminar, ActorRole.COORDINATOR, "koordinator"))
                .as("the coordinator has no seminar edge").isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.view(seminar, ActorRole.MENTOR, "boris"))
                .as("another student's mentor").isInstanceOf(AccessDeniedException.class);
        assertThat(service.overview(ActorRole.MENTOR, "boris")).isEmpty();
        assertThat(service.overview(ActorRole.MENTOR, "ana")).hasSize(2);
        assertThat(service.view(conference, ActorRole.MENTOR, "ana").mayCreate())
                .as("the mentor does not assemble a conference commission").isFalse();
    }

    @Test
    void the_coordinator_assembles_a_conference_commission_once_the_school_has_named_its_representative() {
        service.create(conference, ActorRole.COORDINATOR, "koordinator");
        for (long member : new long[]{ANA, KOORD, STRUCEN}) {
            service.addMember(conference, member, ActorRole.COORDINATOR, "koordinator");
        }
        assertThat(service.view(conference, ActorRole.COORDINATOR, "koordinator").issues())
                .containsExactly("SCHOOL_NOT_NAMED");

        long event = jdbc.queryForObject("SELECT event_id FROM activity_submission WHERE id = ?", Long.class, conference);
        as("COORDINATOR", "koordinator", "UPDATE activity_event SET status = 'CLOSED' WHERE id = " + event);
        as("COORDINATOR", "koordinator", "UPDATE activity_event SET status = 'SCHEDULED', held_on = TIMESTAMPTZ "
                + "'2098-04-01 08:00Z', school_representative_id = " + STRUCEN + " WHERE id = " + event);

        CommissionService.View ready = service.view(conference, ActorRole.COORDINATOR, "koordinator");
        assertThat(ready.issues()).isEmpty();
        assertThat(ready.nextStatuses()).containsExactly("APPROVED");

        service.step(conference, CommissionStatus.APPROVED, null, ActorRole.COORDINATOR, "koordinator");

        assertThat(service.view(conference, ActorRole.COORDINATOR, "koordinator").commissionStatus()).isEqualTo("APPROVED");
        assertThat(submissionStatus(conference)).as("the outcome is A42.5's").isEqualTo("ACCEPTED");
    }
}
