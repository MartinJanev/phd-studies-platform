package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.enumerations.ActivityEventStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import mk.ukim.finki.phd.repository.activities.ActivityEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A42.1b: the event funnel against V59's real guard. */
@SpringBootTest
@Testcontainers
class ActivityEventTransitionServiceTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired ActivityEventTransitionService transitions;
    @Autowired ActivityEventService service;
    @Autowired ActivityEventRepository events;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    private long eventId;

    @BeforeEach
    void seed() {
        jdbc.execute("TRUNCATE activity_event, app_user_study_program, app_user, study_program RESTART IDENTITY CASCADE");
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1, 'INF', 'Информатика', 'Informatics', 3, 180);
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, active)
            VALUES (1, 'koordinator', 'x', 'Координатор', 'k@e.mk', 'COORDINATOR', TRUE);
            INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by) VALUES (1, 1, 'test');
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (2, 'KNI', 'КНИ', 'CSE', 3, 180);
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, active)
            VALUES (2, 'drug', 'x', 'Друг координатор', 'd@e.mk', 'COORDINATOR', TRUE);
            INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by) VALUES (2, 2, 'test');
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, active)
            VALUES (3, 'bez', 'x', 'Координатор без програма', 'b@e.mk', 'COORDINATOR', TRUE);
            """);
        eventId = jdbc.queryForObject("""
            INSERT INTO activity_event (definition_id, academic_year)
            SELECT id, '2098/2099' FROM activity_definition WHERE code = 'КОНФ-1'
            RETURNING id
            """, Long.class);
    }

    @Test
    void a_pending_deadline_and_the_step_land_in_one_update_with_its_history() {
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            events.findById(eventId).orElseThrow().setSubmissionDeadline(Instant.parse("2098-03-01T22:59:00Z"));
            transitions.transition(eventId, ActivityEventStatus.OPEN, ActorRole.COORDINATOR, "koordinator", null);
        });

        assertThat(jdbc.queryForObject("SELECT status FROM activity_event WHERE id = ?", String.class, eventId))
                .isEqualTo("OPEN");
        assertThat(jdbc.queryForObject("""
                SELECT actor_user FROM activity_event_status_change WHERE event_id = ? AND to_status = 'OPEN'
                """, String.class, eventId)).isEqualTo("koordinator");
    }

    @Test
    void the_guard_refuses_a_step_without_its_deadline() {
        assertThatThrownBy(() -> transitions.transition(
                eventId, ActivityEventStatus.OPEN, ActorRole.COORDINATOR, "koordinator", null))
                .isInstanceOf(TransitionNotAllowedException.class);
        assertThat(jdbc.queryForObject("SELECT status FROM activity_event WHERE id = ?", String.class, eventId))
                .isEqualTo("DRAFT");
    }

    @Test
    void a_candidate_has_no_edge() {
        assertThatThrownBy(() -> transitions.transition(
                eventId, ActivityEventStatus.OPEN, ActorRole.CANDIDATE, "ana", null))
                .isInstanceOf(TransitionNotAllowedException.class);
    }

    @Test
    void the_service_records_the_deadline_and_opens_in_one_step() {
        service.step(eventId, ActivityEventStatus.OPEN,
                new ActivityEventService.StepInput(Instant.parse("2098-03-01T22:59:00Z"), null, null, null, null),
                ActorRole.COORDINATOR, "koordinator");
        assertThat(jdbc.queryForObject("SELECT status FROM activity_event WHERE id = ?", String.class, eventId))
                .isEqualTo("OPEN");
        assertThat(service.detail(eventId, ActorRole.COORDINATOR, "koordinator").nextStatuses())
                .containsExactly(ActivityEventStatus.CLOSED);
    }

    @Test
    void the_event_is_shared_so_a_coordinator_of_any_programme_sees_and_steps_it() {
        // V79: one КОНФ-1 for every programme, not one per programme.
        assertThat(service.definitions(ActorRole.COORDINATOR, "drug"))
                .extracting(d -> d.getCode()).containsExactly("КОНФ-1", "СЕМ-1", "КОНФ-2", "СЕМ-2", "КОНФ-3");
        assertThat(service.events(ActorRole.COORDINATOR, "drug")).extracting(e -> e.getId()).containsExactly(eventId);
        service.step(eventId, ActivityEventStatus.OPEN,
                new ActivityEventService.StepInput(Instant.parse("2098-03-01T22:59:00Z"), null, null, null, null),
                ActorRole.COORDINATOR, "drug");
        assertThat(jdbc.queryForObject("SELECT status FROM activity_event WHERE id = ?", String.class, eventId))
                .isEqualTo("OPEN");
    }

    @Test
    void a_coordinator_without_a_programme_neither_sees_nor_steps_it() {
        assertThat(service.definitions(ActorRole.COORDINATOR, "bez")).isEmpty();
        assertThat(service.events(ActorRole.COORDINATOR, "bez")).isEmpty();
        assertThatThrownBy(() -> service.detail(eventId, ActorRole.COORDINATOR, "bez"))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        // The database refuses it too (V79, actor_acts_on_any_programme).
        new TransactionTemplate(txManager).executeWithoutResult(tx ->
                events.findById(eventId).orElseThrow().setSubmissionDeadline(Instant.parse("2098-03-01T22:59:00Z")));
        assertThatThrownBy(() -> transitions.transition(
                eventId, ActivityEventStatus.OPEN, ActorRole.COORDINATOR, "bez", null))
                .isInstanceOf(TransitionNotAllowedException.class);
    }
}
