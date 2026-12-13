package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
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

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Slice 3b — forming the two прелиминарни листи (Art. 26, 27).
 *
 * <p>Three programme slots and four eligible candidates, so every test exercises the line
 * Art. 20(5)'s places draw through Art. 27(1)'s ranking.
 */
@SpringBootTest
@Testcontainers
class AdmissionListServiceTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired AdmissionListService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactionManager;

    private static final Long CSP = 1L;

    /**
     * Tags a test that submits a candidature itself, so it needs the конкурс still open and
     * closes it with {@link #closeTheCall()}. Every other test starts after the close: the
     * листи come „по завршувањето на Конкурсот“ (Art. 26(1), V40).
     */
    private static final String CALL_STILL_OPEN = "call-still-open";

    @BeforeEach
    void seed(TestInfo test) {
        jdbc.execute("""
            TRUNCATE admission_list_entry, admission_list, application_condition_result,
                     application_status_change, mentor_consent, call_study_program_mentor, mentor,
                     prior_education, application, app_user, call_study_program, candidate, call, professor, study_program
            RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Информатика','Informatics',3,180);

            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (1,'2030/2031','Конкурс','Call','ACTIVE', DATE '2030-03-01', DATE '2030-10-01',
                    TIMESTAMPTZ '2030-04-30 21:59Z', TIMESTAMPTZ '2030-05-15 10:00Z',
                    TIMESTAMPTZ '2030-05-25 21:59Z', TIMESTAMPTZ '2030-06-10 10:00Z',
                    TIMESTAMPTZ '2030-09-15 21:59Z','ФИНКИ','Просек и истражувачки интерес.');

            -- three places, four eligible candidates: the line falls between 3 and 4
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,3,60000,300,360,8.00,'B2');

            -- The person and the accreditation are separate rows since V22.
            INSERT INTO professor (id, first_name, last_name, email)
            VALUES (1,'Билјана','Тојтовска','b@finki.mk');
            INSERT INTO mentor (id, professor_id, active) VALUES (1,1,TRUE);
            INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1,1,10);

            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'А','А','a@example.mk', DATE '1998-01-01','MK','NATIONAL_ID','101'),
                   (2,'Б','Б','b@example.mk', DATE '1998-01-02','MK','NATIONAL_ID','102'),
                   (3,'В','В','c@example.mk', DATE '1998-01-03','MK','NATIONAL_ID','103'),
                   (4,'Г','Г','d@example.mk', DATE '1998-01-04','MK','NATIONAL_ID','104'),
                   (5,'Д','Д','e@example.mk', DATE '1998-01-05','MK','NATIONAL_ID','105'),
                   (6,'Ѓ','Ѓ','f@example.mk', DATE '1998-01-06','MK','NATIONAL_ID','106');

            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status,
                                     submitted_at, proposed_mentor_id)
            VALUES (1,1,1,'INF-0001','ELIGIBLE', TIMESTAMPTZ '2030-04-20 10:00Z',1),
                   (2,2,1,'INF-0002','ELIGIBLE', TIMESTAMPTZ '2030-04-20 11:00Z',1),
                   (3,3,1,'INF-0003','ELIGIBLE', TIMESTAMPTZ '2030-04-20 12:00Z',1),
                   (4,4,1,'INF-0004','ELIGIBLE', TIMESTAMPTZ '2030-04-20 13:00Z',1),
                   (5,5,1,'INF-0005','INELIGIBLE', TIMESTAMPTZ '2030-04-20 14:00Z',NULL);

            INSERT INTO mentor_consent (application_id, mentor_id, stage, granted)
            VALUES (1,1,'INITIAL',TRUE),(2,1,'INITIAL',TRUE),(3,1,'INITIAL',TRUE),(4,1,'INITIAL',TRUE);

            -- V36: the координатор of this programme.
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, active)
            VALUES (1,'koordinator','x','Координатор','k@finki.mk','COORDINATOR',TRUE);
            INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by)
            VALUES (1,1,'test');
            """);
        if (!test.getTags().contains(CALL_STILL_OPEN)) {
            closeTheCall();
        }
    }

    private void closeTheCall() {
        jdbc.update("UPDATE call SET status = 'CLOSED' WHERE id = 1");
    }

    private static Map<Long, Integer> ranks(long... idsInOrder) {
        Map<Long, Integer> m = new LinkedHashMap<>();
        int place = 1;
        for (long id : idsInOrder) {
            m.put(id, place++);
        }
        return m;
    }

    private String status(long id) {
        return jdbc.queryForObject("SELECT status FROM application WHERE id = ?", String.class, id);
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    // ── forming the lists ───────────────────────────────────────────────────────────────

    @Test
    void the_places_decide_where_the_line_falls_through_the_councils_ranking() {
        service.buildPreliminaryLists(CSP, ranks(3, 1, 4, 2), ActorRole.SP_COUNCIL, "sovet");

        // three places, so the совет's first three are admitted — in THEIR order, not by code
        assertThat(status(3)).isEqualTo("PRELIMINARY_ACCEPTED");
        assertThat(status(1)).isEqualTo("PRELIMINARY_ACCEPTED");
        assertThat(status(4)).isEqualTo("PRELIMINARY_ACCEPTED");
        assertThat(status(2)).isEqualTo("PRELIMINARY_REJECTED");

        var view = service.preliminary(CSP, ActorRole.SP_COUNCIL, "sovet");
        assertThat(view.admittedEntries()).hasSize(3);
        assertThat(view.admittedEntries()).extracting(e -> e.getApplication().getApplicationCode())
                .containsExactly("INF-0003", "INF-0001", "INF-0004");
        assertThat(view.admittedEntries()).extracting(e -> e.getRank()).containsExactly(1, 2, 3);
    }

    /**
     * RC.14, Art. 20(3): a candidate whose mentor has no free place is not admitted on that
     * mentor. They go to the rejected list with NO_MENTOR_CAPACITY and the next on the ranking
     * takes the place; the build no longer rolls back as a whole.
     */
    @Test
    void a_full_mentor_rejects_that_candidate_and_the_line_moves_on() {
        jdbc.execute("""
            UPDATE call_study_program_mentor SET slots = 1 WHERE mentor_id = 1;
            INSERT INTO professor (id, first_name, last_name, email) VALUES (2,'Слободан','Калајџиски','s@finki.mk');
            INSERT INTO mentor (id, professor_id, active) VALUES (2,2,TRUE);
            INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1,2,10);
            UPDATE application SET proposed_mentor_id = 2 WHERE id IN (2, 4);
            UPDATE mentor_consent SET mentor_id = 2 WHERE application_id IN (2, 4);
            """);

        service.buildPreliminaryLists(CSP, ranks(1, 3, 2, 4), ActorRole.SP_COUNCIL, "sovet");

        assertThat(status(1)).isEqualTo("PRELIMINARY_ACCEPTED");
        assertThat(status(3)).isEqualTo("PRELIMINARY_REJECTED");
        assertThat(status(2)).isEqualTo("PRELIMINARY_ACCEPTED");
        assertThat(status(4)).isEqualTo("PRELIMINARY_ACCEPTED");
        assertThat(jdbc.queryForObject("""
                SELECT reason_code FROM application_status_change WHERE application_id = 3 AND to_status = 'PRELIMINARY_REJECTED'
                """, String.class)).isEqualTo("NO_MENTOR_CAPACITY");
        var view = service.preliminary(CSP, ActorRole.SP_COUNCIL, "sovet");
        assertThat(view.admittedEntries()).extracting(e -> e.getApplication().getApplicationCode())
                .containsExactly("INF-0001", "INF-0002", "INF-0004");
    }

    @Test
    @Tag(CALL_STILL_OPEN)
    void concurrent_lists_in_one_call_share_the_last_mentor_place() throws Exception {
        jdbc.execute("""
            UPDATE call_study_program_mentor SET slots = 1 WHERE mentor_id = 1;
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (2,'KNI','Компјутерски науки','Computer Science',3,180);
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (2,1,2,2,60000,300,360,8.00,'B2');
            INSERT INTO professor (id, first_name, last_name, email) VALUES (2,'Слободан','Калајџиски','s@finki.mk');
            INSERT INTO mentor (id, professor_id, active) VALUES (2,2,TRUE);
            INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots)
            VALUES (2,1,1),(2,2,2);
            UPDATE application SET call_study_program_id = 2 WHERE id IN (3,4);
            UPDATE application SET proposed_mentor_id = 2 WHERE id = 4;
            UPDATE mentor_consent SET mentor_id = 2 WHERE application_id = 4;
            """);
        closeTheCall();

        var transactions = new TransactionTemplate(transactionManager);
        var thread = Executors.newSingleThreadExecutor();
        try {
            var secondBackend = new CompletableFuture<Integer>();
            var secondBuild = transactions.execute(tx -> {
                service.buildPreliminaryLists(CSP, ranks(1, 2), ActorRole.SP_COUNCIL, "sovet");
                var build = thread.submit(() -> transactions.executeWithoutResult(second -> {
                    secondBackend.complete(count("SELECT pg_backend_pid()"));
                    service.buildPreliminaryLists(2L, ranks(3, 4), ActorRole.SP_COUNCIL, "sovet");
                }));
                // Keep the first admission uncommitted until PostgreSQL reports the second
                // build is blocked by it. A check before this wait reads a stale free place.
                assertThatCode(() -> {
                    int pid = secondBackend.get(5, TimeUnit.SECONDS);
                    long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
                    while (count("SELECT cardinality(pg_blocking_pids(" + pid + "))") == 0) {
                        assertThat(System.nanoTime()).isLessThan(deadline);
                        Thread.sleep(10);
                    }
                }).doesNotThrowAnyException();
                return build;
            });
            secondBuild.get(10, TimeUnit.SECONDS);
        } finally {
            thread.shutdownNow();
        }

        assertThat(status(1)).isEqualTo("PRELIMINARY_ACCEPTED");
        assertThat(status(3)).isEqualTo("PRELIMINARY_REJECTED");
        assertThat(status(4)).isEqualTo("PRELIMINARY_ACCEPTED");
        var second = service.preliminary(2L, ActorRole.SP_COUNCIL, "sovet");
        assertThat(second.admittedEntries()).extracting(e -> e.getRank()).containsExactly(2);
        assertThat(second.rejectedEntries()).extracting(e -> e.getRank()).containsExactly(1);
        assertThat(jdbc.queryForObject("""
                SELECT reason_code FROM application_status_change WHERE application_id = 3 AND to_status = 'PRELIMINARY_REJECTED'
                """, String.class)).isEqualTo("NO_MENTOR_CAPACITY");
    }

    @Test
    void the_posebna_lista_holds_both_the_unranked_and_the_ineligible() {
        service.buildPreliminaryLists(CSP, ranks(1, 2, 3, 4), ActorRole.SP_COUNCIL, "sovet");

        // Art. 26(2) is for those failing условите И критериумите: candidate 4 met the
        // conditions but not the criteria, candidate 5 failed the conditions outright.
        var view = service.preliminary(CSP, ActorRole.SP_COUNCIL, "sovet");
        assertThat(view.rejectedEntries()).extracting(e -> e.getApplication().getApplicationCode())
                .containsExactlyInAnyOrder("INF-0004", "INF-0005");
        // the ineligible one keeps its status — nothing about it changed
        assertThat(status(5)).isEqualTo("INELIGIBLE");
        assertThat(status(4)).isEqualTo("PRELIMINARY_REJECTED");
    }

    @Test
    void an_incomplete_or_tied_ranking_is_refused_before_anything_moves() {
        Map<Long, Integer> missingOne = ranks(1, 2, 3);
        assertThatThrownBy(() -> service.buildPreliminaryLists(CSP, missingOne, ActorRole.SP_COUNCIL, "sovet"))
                .isInstanceOf(IllegalArgumentException.class);

        Map<Long, Integer> tied = new LinkedHashMap<>(Map.of(1L, 1, 2L, 1, 3L, 2, 4L, 3));
        assertThatThrownBy(() -> service.buildPreliminaryLists(CSP, tied, ActorRole.SP_COUNCIL, "sovet"))
                .isInstanceOf(IllegalArgumentException.class);

        // nothing half-done: no lists, no statuses moved
        assertThat(count("SELECT count(*) FROM admission_list")).isZero();
        assertThat(status(1)).isEqualTo("ELIGIBLE");
    }

    @Test
    void the_lists_are_formed_once() {
        service.buildPreliminaryLists(CSP, ranks(1, 2, 3, 4), ActorRole.SP_COUNCIL, "sovet");
        assertThatThrownBy(() -> service.buildPreliminaryLists(CSP, ranks(1, 2, 3, 4), ActorRole.SP_COUNCIL, "sovet"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @Tag(CALL_STILL_OPEN)
    void forming_is_refused_while_a_candidature_is_still_under_review() {
        jdbc.update("""
                INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
                VALUES (6, 6, 1, 'INF-0006', 'UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2030-04-20 15:00Z')
                """);
        closeTheCall();

        // Art. 26(1): the листа comes "по завршувањето на Конкурсот". Someone still at a gate
        // would appear on neither list and could not appeal a листа they were never on.
        assertThatThrownBy(() -> service.buildPreliminaryLists(CSP, ranks(1, 2, 3, 4), ActorRole.SP_COUNCIL, "sovet"))
                .hasStackTraceContaining("cannot be formed while candidatures are still under review");
        assertThat(count("SELECT count(*) FROM admission_list")).isZero();
    }

    @Test
    @Tag(CALL_STILL_OPEN)
    void the_database_refuses_an_early_preliminary_list_even_without_the_service() {
        jdbc.update("""
                INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
                VALUES (6, 6, 1, 'INF-0006', 'SUBMITTED', TIMESTAMPTZ '2030-04-20 15:00Z')
                """);
        closeTheCall();

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO admission_list (call_study_program_id, list_type, published)
                VALUES (1, 'PRELIMINARY_ADMITTED', FALSE)
                """))
                .hasStackTraceContaining("cannot be formed while candidatures are still under review");
    }

    @Test
    @Tag(CALL_STILL_OPEN)
    void forming_is_refused_while_the_call_is_still_open() {
        // Art. 26(1): „по завршувањето на Конкурсот“. While candidates may still submit, a
        // листа formed now would leave every later, in-time submission on no list at all.
        assertThatThrownBy(() -> service.buildPreliminaryLists(CSP, ranks(1, 2, 3, 4), ActorRole.SP_COUNCIL, "sovet"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("council.lists.error.callOpen");
        assertThat(count("SELECT count(*) FROM admission_list")).isZero();
        assertThat(status(1)).isEqualTo("ELIGIBLE");
    }

    @Test
    @Tag(CALL_STILL_OPEN)
    void the_database_refuses_a_list_for_an_open_call_even_without_the_service() {
        // admission_list_preliminary_readiness_tg, as replaced by V40.
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO admission_list (call_study_program_id, list_type, published)
                VALUES (1, 'PRELIMINARY_REJECTED', FALSE)
                """))
                .hasStackTraceContaining("по завршувањето на Конкурсот");
    }

    @Test
    void only_the_council_forms_the_lists_never_the_coordinator() {
        // Art. 27(2): the совет forms the прелиминарни листи. V39 took back the rows V12 had
        // copied to the координатор (RC.1).
        assertThatThrownBy(() -> service.buildPreliminaryLists(
                CSP, ranks(1, 2, 3, 4), ActorRole.COORDINATOR, "koordinator"))
                .isInstanceOf(TransitionNotAllowedException.class);
        assertThat(status(1)).isEqualTo("ELIGIBLE");
    }

    // ── publication ─────────────────────────────────────────────────────────────────────

    @Test
    void publishing_freezes_the_list_and_its_entries() {
        service.buildPreliminaryLists(CSP, ranks(1, 2, 3, 4), ActorRole.SP_COUNCIL, "sovet");
        var published = service.publish(CSP, "PRELIMINARY_ADMITTED", ActorRole.SP_COUNCIL, "sovet");

        assertThat(published.isPublished()).isTrue();
        assertThat(published.getPublishedBy()).isEqualTo("sovet");

        // Art. 29(3)/invariant 3, via V7 — asserting the trigger's own message, not merely
        // that something threw.
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE admission_list SET published_by = 'x' WHERE id = ?", published.getId()))
                .hasStackTraceContaining("a published list is immutable");
        assertThatThrownBy(() -> jdbc.update("""
                UPDATE admission_list_entry SET note = 'x' WHERE admission_list_id = ?
                """, published.getId()))
                .hasStackTraceContaining("entries of a published list are immutable");
    }

    @Test
    void a_list_is_published_once_and_only_a_preliminary_one() {
        service.buildPreliminaryLists(CSP, ranks(1, 2, 3, 4), ActorRole.SP_COUNCIL, "sovet");
        service.publish(CSP, "PRELIMINARY_ADMITTED", ActorRole.SP_COUNCIL, "sovet");

        assertThatThrownBy(() -> service.publish(CSP, "PRELIMINARY_ADMITTED", ActorRole.SP_COUNCIL, "sovet"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.publish(CSP, "FINAL", ActorRole.SP_COUNCIL, "sovet"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void the_published_view_shows_a_code_and_never_a_name() {
        service.buildPreliminaryLists(CSP, ranks(1, 2, 3, 4), ActorRole.SP_COUNCIL, "sovet");
        service.publish(CSP, "PRELIMINARY_ADMITTED", ActorRole.SP_COUNCIL, "sovet");

        // Art. 26(3), invariant 1. The view is the публикација; identity stays behind it.
        var rows = jdbc.queryForList(
                "SELECT * FROM published_admission_list WHERE list_type = 'PRELIMINARY_ADMITTED'");
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).keySet()).contains("application_code", "rank");
        assertThat(rows.get(0).keySet()).doesNotContain("first_name", "last_name", "email");
    }

    // ── what the screen is given ────────────────────────────────────────────────────────

    @Test
    void before_forming_the_screen_offers_the_eligible_to_rank_and_names_the_places() {
        var view = service.preliminary(CSP, ActorRole.SP_COUNCIL, "sovet");

        assertThat(view.formed()).isFalse();
        assertThat(view.availableSlots()).isEqualTo(3);
        assertThat(view.toRank()).hasSize(4);
        assertThat(view.ineligible()).extracting(a -> a.getApplicationCode()).containsExactly("INF-0005");
        assertThat(view.blocking()).isEmpty();
        // renderable after the transaction closes — a real field, never an id
        view.toRank().forEach(c ->
                assertThat(c.application().getCandidate().getFirstName()).isNotBlank());
    }
}
