package mk.ukim.finki.phd.service.progress;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.HoldGround;
import mk.ukim.finki.phd.model.enumerations.StudentAttention;
import mk.ukim.finki.phd.model.enumerations.StudentEndReason;
import mk.ukim.finki.phd.service.common.AdminService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RC.15: a doctoral student's status after enrollment (Art. 76–79, 86), through the real
 * PostgreSQL guards of V35.
 *
 * <p>Student 1 enrolled under a конкурс whose teaching started on 2024-10-01, so their рок
 * (Art. 76(1)) is 2030-10-01 — in the future. Student 2's конкурс started on 2015-10-01, so
 * their рок ran out on 2021-10-01.
 */
@SpringBootTest
@Testcontainers
class StudentStatusServiceTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired StudentStatusService service;
    @Autowired AdminService admin;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    private static final long ANA = 1L;      // рок in the future
    private static final long BOJAN = 2L;    // рок long past
    private static final ActorRole COUNCIL = ActorRole.SP_COUNCIL;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE doctoral_student_status_change, doctoral_student_deadline_extension, doctoral_student_hold,
                     application_status_change, doctoral_student, mentor_consent, call_study_program_mentor,
                     application, app_user, mentor, candidate, call_study_program, call, professor,
                     study_program RESTART IDENTITY CASCADE
            """);
        // Two students who enrolled years ago. The admission gates (mentor consent, the signed
        // договор, the enrollment window) are not what is under test, and one of these
        // конкурси closed in 2015 — so the rows are placed with those triggers off, for this
        // transaction only. V35's own guards are exercised by every test below.
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Informatika','Informatics',3,180);
            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (1,'2024/2025','Call','Call','PUBLISHED',DATE '2024-03-01',DATE '2024-10-01',
                    TIMESTAMPTZ '2024-04-30 21:59Z',TIMESTAMPTZ '2024-05-15 10:00Z',
                    TIMESTAMPTZ '2024-05-25 21:59Z',TIMESTAMPTZ '2024-06-10 10:00Z',
                    TIMESTAMPTZ '2024-09-15 21:59Z','FINKI','Criteria'),
                   (2,'2015/2016','Call','Call','PUBLISHED',DATE '2015-03-01',DATE '2015-10-01',
                    TIMESTAMPTZ '2015-04-30 21:59Z',TIMESTAMPTZ '2015-05-15 10:00Z',
                    TIMESTAMPTZ '2015-05-25 21:59Z',TIMESTAMPTZ '2015-06-10 10:00Z',
                    TIMESTAMPTZ '2015-09-15 21:59Z','FINKI','Criteria');
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2'), (2,2,1,10,60000,300,360,8.00,'B2');
            INSERT INTO professor (id, first_name, last_name, email) VALUES (1,'M','Mentor','m@example.mk');
            INSERT INTO mentor (id, professor_id) VALUES (1,1);
            INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots) VALUES (1,1,5), (2,1,5);
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ana','A','ana@example.mk',DATE '1998-04-12','MK','NATIONAL_ID','120'),
                   (2,'Bojan','B','bojan@example.mk',DATE '1987-01-01','MK','NATIONAL_ID','130');
            INSERT INTO app_user (username,password_hash,full_name,email,role,candidate_id,active)
            VALUES ('ana','x','Ana A','ana@example.mk','CANDIDATE',1,TRUE);
            -- V36/V37: a координатор changes a status only on their own programme.
            INSERT INTO app_user (username,password_hash,full_name,email,role,active)
            VALUES ('koordinator','x','Koordinator','k@example.mk','COORDINATOR',TRUE);
            INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by)
            SELECT id, 1, 'test' FROM app_user WHERE username = 'koordinator';
            INSERT INTO application (id,candidate_id,call_study_program_id,application_code,status,submitted_at,proposed_mentor_id)
            VALUES (1,1,1,'INF-0001','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',1),
                   (2,2,2,'INF-0002','ENROLLED',TIMESTAMPTZ '2015-04-20 10:00Z',1);
            INSERT INTO doctoral_student (id, application_id, matriculation_number)
            VALUES (1,1,'M-2024-001'), (2,2,'M-2015-001');
            """);
        });
    }

    private String status(long id) {
        return jdbc.queryForObject("SELECT academic_status FROM doctoral_student WHERE id = ?", String.class, id);
    }

    private StudentStatusService.Overview overview(long id) {
        return service.detail(id, COUNCIL, "sovet").overview();
    }

    // ---- Art. 76: the рок ------------------------------------------------------

    @Test
    void the_deadline_is_six_years_from_the_start_of_teaching() {
        assertThat(overview(ANA).deadline()).isEqualTo(LocalDate.of(2030, 10, 1));
        assertThat(overview(ANA).deadlinePassed()).isFalse();
        assertThat(overview(BOJAN).deadline()).isEqualTo(LocalDate.of(2021, 10, 1));
        assertThat(overview(BOJAN).deadlinePassed()).isTrue();
        assertThat(service.students(COUNCIL, "sovet")).hasSize(2);
        assertThat(service.forCandidate("ana")).extracting(o -> o.student().getMatriculationNumber())
                .containsExactly("M-2024-001");
    }

    /**
     * V35 {@code doctoral_student_extension_total_tg}, {@code doctoral_student_extension_months_ck},
     * {@code doctoral_student_extension_decision_ck}, {@code doctoral_student_extension_student_fk}.
     */
    @Test
    void the_deadline_can_be_extended_by_two_years_in_total_and_no_more() {
        service.extendDeadline(ANA, 12, "02-100/1", COUNCIL, "sovet");
        assertThat(overview(ANA).deadline()).isEqualTo(LocalDate.of(2031, 10, 1));
        service.extendDeadline(ANA, 12, "02-200/1", COUNCIL, "sovet");
        assertThat(overview(ANA).extensionMonths()).isEqualTo(24);

        assertThatThrownBy(() -> service.extendDeadline(ANA, 1, "02-300/1", COUNCIL, "sovet"))
                .hasMessage("students.error.extensionLimit");
        // …and the database holds the line without the service.
        String insert = "INSERT INTO doctoral_student_deadline_extension "
                + "(doctoral_student_id, months, decision_ref, granted_by) VALUES ";
        assertThatThrownBy(() -> jdbc.update(insert + "(1, 1, '02-300/1', 'sovet')"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("Art. 76(3)");
        assertThatThrownBy(() -> jdbc.update(insert + "(2, 0, '02-300/1', 'sovet')"))
                .hasMessageContaining("doctoral_student_extension_months_ck");
        assertThatThrownBy(() -> jdbc.update(insert + "(2, 1, '  ', 'sovet')"))
                .hasMessageContaining("doctoral_student_extension_decision_ck");
        assertThatThrownBy(() -> jdbc.update(insert + "(99, 1, 'x', 'sovet')"))
                .hasMessageContaining("doctoral_student_extension_student_fk");
    }

    @Test
    void an_extension_needs_a_decision_and_is_only_given_before_the_deadline_runs_out() {
        assertThatThrownBy(() -> service.extendDeadline(ANA, 6, " ", COUNCIL, "sovet"))
                .hasMessage("students.error.decisionRequired");
        assertThatThrownBy(() -> service.extendDeadline(ANA, 0, "02-1", COUNCIL, "sovet"))
                .hasMessage("students.error.extensionLimit");
        // Art. 76(3): „пред истекот на рокот“.
        assertThatThrownBy(() -> service.extendDeadline(BOJAN, 6, "02-1", COUNCIL, "sovet"))
                .hasMessage("students.error.deadlinePassed");
    }

    // ---- Art. 77–78: мирување --------------------------------------------------

    @Test
    void a_hold_stops_the_clock_and_resuming_adds_the_time_on_hold_to_the_deadline() {
        LocalDate from = LocalDate.now().minusDays(100);
        service.putOnHold(ANA, HoldGround.ILLNESS, " 02-55/3 ", from, null, COUNCIL, "sovet");

        assertThat(status(ANA)).isEqualTo("ON_HOLD");
        assertThat(overview(ANA).clockStopped()).isTrue();
        assertThat(overview(ANA).deadline()).isEqualTo(LocalDate.of(2030, 10, 1).plusDays(100));

        service.resume(ANA, LocalDate.now().minusDays(40), "reactivated", COUNCIL, "sovet");

        assertThat(status(ANA)).isEqualTo("ENROLLED_DOCTORAL");
        var after = service.detail(ANA, COUNCIL, "sovet");
        assertThat(after.overview().clockStopped()).isFalse();
        assertThat(after.overview().deadline()).isEqualTo(LocalDate.of(2030, 10, 1).plusDays(60));
        assertThat(after.holds()).singleElement().satisfies(h -> {
            assertThat(h.getGround()).isEqualTo("ILLNESS");
            assertThat(h.getDecisionRef()).isEqualTo("02-55/3");
            assertThat(h.getEndedOn()).isEqualTo(LocalDate.now().minusDays(40));
        });
        assertThat(after.history()).extracting(c -> c.getFromStatus() + ">" + c.getToStatus() + " " + c.getActorRole()
                        + " " + c.getActorUser() + " " + c.getNote())
                .containsExactly("ENROLLED_DOCTORAL>ON_HOLD SP_COUNCIL sovet 02-55/3",
                        "ON_HOLD>ENROLLED_DOCTORAL SP_COUNCIL sovet reactivated");
    }

    @Test
    void a_hold_needs_a_ground_a_decision_and_a_date_that_is_not_in_the_future() {
        assertThatThrownBy(() -> service.putOnHold(ANA, null, "02-1", LocalDate.now(), null, COUNCIL, "sovet"))
                .hasMessage("students.error.holdIncomplete");
        assertThatThrownBy(() -> service.putOnHold(ANA, HoldGround.FAMILY, "  ", LocalDate.now(), null, COUNCIL, "sovet"))
                .hasMessage("students.error.decisionRequired");
        assertThatThrownBy(() -> service.putOnHold(ANA, HoldGround.FAMILY, "02-1", LocalDate.now().plusDays(1), null,
                COUNCIL, "sovet")).hasMessage("students.error.futureDate");
        assertThat(status(ANA)).isEqualTo("ENROLLED_DOCTORAL");
        assertThat(service.detail(ANA, COUNCIL, "sovet").holds()).isEmpty();
    }

    @Test
    void a_student_on_hold_cannot_be_put_on_hold_again_and_resuming_needs_a_sensible_date() {
        LocalDate from = LocalDate.now().minusDays(10);
        service.putOnHold(ANA, HoldGround.FAMILY, "02-1", from, null, COUNCIL, "sovet");

        assertThatThrownBy(() -> service.putOnHold(ANA, HoldGround.FAMILY, "02-2", from, null, COUNCIL, "sovet"))
                .hasMessage("students.error.wrongStatus");
        assertThatThrownBy(() -> service.interrupt(ANA, null, COUNCIL, "sovet"))
                .hasMessage("students.error.wrongStatus");
        assertThatThrownBy(() -> service.resume(ANA, null, null, COUNCIL, "sovet"))
                .hasMessage("students.error.resumeDate");
        assertThatThrownBy(() -> service.resume(ANA, from.minusDays(1), null, COUNCIL, "sovet"))
                .hasMessage("students.error.resumeDate");
        assertThat(status(ANA)).isEqualTo("ON_HOLD");
    }

    /**
     * V35 {@code doctoral_student_hold_active_tg}, {@code doctoral_student_hold_open_uq},
     * {@code doctoral_student_hold_ground_ck}, {@code doctoral_student_hold_dates_ck},
     * {@code doctoral_student_hold_decision_ck}, {@code doctoral_student_hold_student_fk}.
     */
    @Test
    void the_database_keeps_the_hold_periods_honest_without_the_service() {
        String insert = "INSERT INTO doctoral_student_hold "
                + "(doctoral_student_id, ground, decision_ref, started_on, ended_on) VALUES ";
        assertThatThrownBy(() -> jdbc.update(insert + "(1,'BOREDOM','02-1',DATE '2025-01-01',NULL)"))
                .hasMessageContaining("doctoral_student_hold_ground_ck");
        assertThatThrownBy(() -> jdbc.update(insert + "(1,'FAMILY','02-1',DATE '2025-02-01',DATE '2025-01-01')"))
                .hasMessageContaining("doctoral_student_hold_dates_ck");
        assertThatThrownBy(() -> jdbc.update(insert + "(1,'FAMILY',' ',DATE '2025-01-01',NULL)"))
                .hasMessageContaining("doctoral_student_hold_decision_ck");
        assertThatThrownBy(() -> jdbc.update(insert + "(99,'FAMILY','02-1',DATE '2025-01-01',NULL)"))
                .isInstanceOf(DataAccessException.class);

        // Two open periods at once: the second is refused by the unique index.
        jdbc.update(insert + "(1,'FAMILY','02-1',DATE '2025-01-01',NULL)");
        assertThatThrownBy(() -> jdbc.update(insert + "(1,'ILLNESS','02-2',DATE '2025-03-01',NULL)"))
                .hasMessageContaining("doctoral_student_hold_open_uq");

        // A мирување is for a student who is studying — not one whose status has ended.
        service.end(BOJAN, StudentEndReason.DEADLINE_EXPIRED, null, COUNCIL, "sovet");
        assertThatThrownBy(() -> jdbc.update(insert + "(2,'FAMILY','02-1',DATE '2025-01-01',NULL)"))
                .hasMessageContaining("Art. 77");
        // The periods are kept: a досие with any cannot simply be deleted.
        assertThatThrownBy(() -> jdbc.update("DELETE FROM doctoral_student WHERE id = 1"))
                .hasMessageContaining("doctoral_student_hold_student_fk");
    }

    @Test
    void semesters_require_an_active_student_a_reason_and_the_assigned_programme() {
        ActorRole role = ActorRole.COORDINATOR;
        service.recordSemester(ANA, (short) 4, "Term registration", role, "koordinator");
        assertThat(overview(ANA).student().getCurrentStudyYear()).isEqualTo((short) 2);
        assertThatThrownBy(() -> service.recordSemester(ANA, (short) 5, " ", role, "koordinator"))
                .hasMessage("students.error.noteRequired");
        service.interrupt(ANA, "Interruption", COUNCIL, "sovet");
        assertThatThrownBy(() -> service.recordSemester(ANA, (short) 5, "Registration", role, "koordinator"))
                .hasMessage("students.error.wrongStatus");
        service.resume(ANA, null, null, COUNCIL, "sovet");
        assertThat(overview(ANA).student().getCurrentSemester()).isEqualTo((short) 4);
        jdbc.update("DELETE FROM app_user_study_program WHERE study_program_id = 1");
        assertThatThrownBy(() -> service.recordSemester(ANA, (short) 5, "Registration", role, "koordinator"))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    /** A42.0d: whoever enrols starts in semester I, and the semester cannot be taken away. */
    @Test
    void every_student_starts_in_semester_one_and_always_has_one() {
        assertThat(service.students(COUNCIL, "sovet")).hasSize(2).allSatisfy(o -> {
            assertThat(o.student().getCurrentSemester()).isEqualTo((short) 1);
            assertThat(o.student().getCurrentStudyYear()).isEqualTo((short) 1);
        });
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");   // past V71's guard, to the CHECK
            assertThatThrownBy(() -> jdbc.update("UPDATE doctoral_student SET current_semester = NULL WHERE id = 1"))
                    .hasMessageContaining("student_semester_known_ck");
            tx.setRollbackOnly();
        });
    }

    /** V76: the students V71 left without a semester get the one they are in by now. */
    @Test
    void upgrading_calculates_the_semester_of_every_student_without_one() {
        jdbc.execute("CREATE DATABASE semester_upgrade");
        String url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/semester_upgrade");
        var legacy = new JdbcTemplate(new DriverManagerDataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword()));
        var flyway = Flyway.configure().dataSource(legacy.getDataSource()).locations("classpath:db/migration");
        flyway.target("75").load().migrate();
        // Конкурс n started teaching n months ago; application n is on it.
        legacy.execute("""
            SET LOCAL session_replication_role = replica;
            INSERT INTO call (id, academic_year, name, name_en, status, teaching_starts_on, submission_deadline,
                              preliminary_list_date, appeal_deadline, final_list_date, enrollment_deadline)
            SELECT m, (1000 + m) || '/' || (1001 + m), 'C', 'C', 'DRAFT', (CURRENT_DATE - make_interval(months => m))::date,
                   DATE '2015-04-30', DATE '2015-05-15', DATE '2015-05-25', DATE '2015-06-10', DATE '2015-09-15'
              FROM unnest(ARRAY[0, 5, 6, 26, 80]) m;
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (901, 'UP', 'П', 'P', 3, 180);
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            SELECT id, id, 901, 5, 60000, 300, 360, 8.00, 'B2' FROM call WHERE academic_year LIKE '10%';
            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at)
            SELECT n, n, csp, 'UP-' || n, 'ENROLLED', now()
              FROM unnest(ARRAY[0, 5, 6, 26, 80, 26, 26, 26, 26]) WITH ORDINALITY AS a(csp, n);
            INSERT INTO doctoral_student (id, application_id, matriculation_number, current_semester,
                                          academic_status, ended_reason)
            SELECT n, n, 'M-' || n, CASE WHEN n = 8 THEN 4 END,
                   CASE n WHEN 6 THEN 'ON_HOLD' WHEN 9 THEN 'ENDED' ELSE 'ENROLLED_DOCTORAL' END,
                   CASE n WHEN 9 THEN 'BY_LAW' END
              FROM generate_series(1, 9) n;
            -- 6 has been on hold for the last 12 months; 7 was interrupted for 12 and came back.
            INSERT INTO doctoral_student_hold (doctoral_student_id, ground, decision_ref, started_on)
            VALUES (6, 'ILLNESS', '02-1', (CURRENT_DATE - interval '12 months')::date);
            INSERT INTO doctoral_student_status_change
                (doctoral_student_id, from_status, to_status, actor_role, actor_user, changed_at)
            VALUES (7, 'ENROLLED_DOCTORAL', 'INTERRUPTED', 'SP_COUNCIL', 'sovet', now() - interval '14 months'),
                   (7, 'INTERRUPTED', 'ENROLLED_DOCTORAL', 'SP_COUNCIL', 'sovet', now() - interval '2 months');
            """);

        flyway.target("76").load().migrate();

        assertThat(legacy.queryForList("""
                SELECT id || ':' || COALESCE(current_semester::text, '-') || '/' || COALESCE(current_study_year::text, '-')
                  FROM doctoral_student ORDER BY id
                """, String.class)).containsExactly(
                "1:1/1", "2:1/1",   // just started; five months in
                "3:2/1",            // six months in
                "4:5/3",            // 26 months in: the third year, semester V
                "5:6/3",            // there is none after VI
                "6:3/2", "7:3/2",   // 26 months, of which 12 on hold or interrupted
                "8:4/2",            // recorded by staff: kept
                "9:-/-");           // the status ended
        assertThat(legacy.queryForList("SELECT student_id FROM student_semester_change "
                + "WHERE actor_role = 'SYSTEM' AND note LIKE 'Пресметано%' ORDER BY student_id", Long.class))
                .as("marked as calculated, and only those").containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L);
        // V71's guard is on again: a change still needs an actor and a reason.
        assertThatThrownBy(() -> legacy.update("UPDATE doctoral_student SET current_semester = 2 WHERE id = 1"))
                .hasStackTraceContaining("student_semester_guard_tg");
    }

    // ---- Art. 79: прекин -------------------------------------------------------

    @Test
    void an_interruption_keeps_the_clock_running_and_the_student_may_continue() {
        service.interrupt(ANA, "no semester enrolled", COUNCIL, "sovet");

        assertThat(status(ANA)).isEqualTo("INTERRUPTED");
        assertThat(overview(ANA).clockStopped()).isFalse();
        assertThat(overview(ANA).deadline()).isEqualTo(LocalDate.of(2030, 10, 1));
        // There is no move between прекин and мирување.
        assertThatThrownBy(() -> service.putOnHold(ANA, HoldGround.FAMILY, "02-1", LocalDate.now(), null, COUNCIL, "sovet"))
                .hasMessage("students.error.wrongStatus");

        service.resume(ANA, null, null, COUNCIL, "sovet");   // Art. 79(3); no date needed
        assertThat(status(ANA)).isEqualTo("ENROLLED_DOCTORAL");
    }

    // ---- what arises by itself, and is only pointed out ---------------------------

    private List<StudentAttention> attention(long id) {
        return overview(id).attention();
    }

    private void teachingStarted(LocalDate on) {
        jdbc.update("UPDATE call SET published_on = LEAST(published_on, ?), teaching_starts_on = ? WHERE id = 1",
                on.minusMonths(7), on);
    }

    /** Art. 76(2)–(3): Бојан's рок ran out in 2021; nobody ended the status, and nothing does it alone. */
    @Test
    void a_deadline_that_is_near_or_past_is_pointed_out_and_ends_nothing() {
        teachingStarted(LocalDate.now().minusYears(6).plusMonths(7));
        assertThat(attention(ANA)).doesNotContain(StudentAttention.DEADLINE_NEAR);
        teachingStarted(LocalDate.now().minusYears(6).plusMonths(5));
        assertThat(attention(ANA)).contains(StudentAttention.DEADLINE_NEAR);

        assertThat(attention(BOJAN)).contains(StudentAttention.DEADLINE_EXPIRED)
                .doesNotContain(StudentAttention.DEADLINE_NEAR);
        assertThat(status(BOJAN)).isEqualTo("ENROLLED_DOCTORAL");
        service.end(BOJAN, StudentEndReason.DEADLINE_EXPIRED, null, COUNCIL, "sovet");
        assertThat(attention(BOJAN)).isEmpty();
    }

    /** Art. 78(3)–(4): 15 days after the date the мирување was granted until, if it names one. */
    @Test
    void a_hold_not_reactivated_in_fifteen_days_is_pointed_out() {
        LocalDate from = LocalDate.now().minusDays(100);
        assertThatThrownBy(() -> service.putOnHold(ANA, HoldGround.ILLNESS, "02-1", from, from.minusDays(1),
                COUNCIL, "sovet")).hasMessage("students.error.expectedEnd");

        service.putOnHold(ANA, HoldGround.ILLNESS, "02-1", from, LocalDate.now().minusDays(15), COUNCIL, "sovet");
        assertThat(attention(ANA)).isEmpty();   // the fifteenth day is still in time
        jdbc.update("UPDATE doctoral_student_hold SET expected_end_on = expected_end_on - 1");
        assertThat(attention(ANA)).containsExactly(StudentAttention.HOLD_NOT_REACTIVATED);
        jdbc.update("UPDATE doctoral_student_hold SET expected_end_on = NULL");
        assertThat(attention(ANA)).isEmpty();   // the decision named no date
        assertThat(status(ANA)).isEqualTo("ON_HOLD");
    }

    /** Art. 79(1): more than three semesters, when both readings of question #15 agree. */
    @Test
    void more_than_three_semesters_without_a_new_one_is_pointed_out() {
        teachingStarted(LocalDate.now().minusMonths(17));
        assertThat(attention(ANA)).isEmpty();
        teachingStarted(LocalDate.now().minusMonths(19));
        assertThat(attention(ANA)).containsExactly(StudentAttention.NO_NEW_SEMESTER);
        assertThat(service.students(COUNCIL, "sovet")).filteredOn(o -> o.student().getId() == ANA)
                .singleElement().satisfies(o ->
                        assertThat(o.attention()).containsExactly(StudentAttention.NO_NEW_SEMESTER));

        // Coming back from a прекин starts the count again, and so does a recorded semester.
        service.interrupt(ANA, null, COUNCIL, "sovet");
        assertThat(attention(ANA)).isEmpty();
        service.resume(ANA, null, null, COUNCIL, "sovet");
        assertThat(attention(ANA)).isEmpty();
        jdbc.update("UPDATE doctoral_student_status_change SET changed_at = now() - interval '19 months'");
        assertThat(attention(ANA)).containsExactly(StudentAttention.NO_NEW_SEMESTER);
        service.recordSemester(ANA, (short) 2, "Registration", ActorRole.COORDINATOR, "koordinator");
        assertThat(attention(ANA)).isEmpty();

        // Nothing to enrol in after VI.
        service.recordSemester(ANA, (short) 6, "Registration", ActorRole.COORDINATOR, "koordinator");
        jdbc.update("UPDATE student_semester_change SET changed_at = now() - interval '19 months'");
        assertThat(attention(ANA)).isEmpty();
    }

    /** Art. 86(2), V75: the mentor's place comes back when the status ends, and only then. */
    @Test
    void an_ended_status_frees_the_mentors_place() {
        String taken = "SELECT mentor_places_taken(1, 1, NULL)";
        assertThat(jdbc.queryForObject(taken, Integer.class)).isEqualTo(1);
        service.interrupt(ANA, null, COUNCIL, "sovet");
        assertThat(jdbc.queryForObject(taken, Integer.class)).as("Art. 79(2) is RC.16").isEqualTo(1);

        service.end(ANA, StudentEndReason.BY_LAW, "withdrew", COUNCIL, "sovet");

        assertThat(jdbc.queryForObject(taken, Integer.class)).isZero();
    }

    // ---- Art. 86: престанок ----------------------------------------------------

    @Test
    void each_reason_for_an_ending_has_its_own_condition() {
        // Art. 76(2): only once the рок has run out.
        assertThatThrownBy(() -> service.end(ANA, StudentEndReason.DEADLINE_EXPIRED, null, COUNCIL, "sovet"))
                .hasMessage("students.error.deadlineNotPassed");
        // Art. 78(4): only from a мирување.
        assertThatThrownBy(() -> service.end(ANA, StudentEndReason.NOT_REACTIVATED, null, COUNCIL, "sovet"))
                .hasMessage("students.error.notOnHold");
        // Art. 86(1): the record has to say what happened.
        assertThatThrownBy(() -> service.end(ANA, StudentEndReason.BY_LAW, "  ", COUNCIL, "sovet"))
                .hasMessage("students.error.noteRequired");
        assertThatThrownBy(() -> service.end(ANA, null, "x", COUNCIL, "sovet"))
                .hasMessage("students.error.reasonRequired");
        assertThat(status(ANA)).isEqualTo("ENROLLED_DOCTORAL");

        service.end(BOJAN, StudentEndReason.DEADLINE_EXPIRED, null, COUNCIL, "sovet");
        service.end(ANA, StudentEndReason.BY_LAW, "withdrew at own request", ActorRole.COORDINATOR, "koordinator");

        assertThat(jdbc.queryForObject("SELECT ended_reason FROM doctoral_student WHERE id = 2", String.class))
                .isEqualTo("DEADLINE_EXPIRED");
        assertThat(service.detail(ANA, COUNCIL, "sovet").history()).singleElement().satisfies(c -> {
            assertThat(c.getToStatus()).isEqualTo("ENDED");
            assertThat(c.getEndedReason()).isEqualTo("BY_LAW");
            assertThat(c.getActorRole()).isEqualTo("COORDINATOR");
            assertThat(c.getNote()).isEqualTo("withdrew at own request");
        });
        // Nothing is deleted, and the application is still the admissions record it was.
        assertThat(jdbc.queryForObject("SELECT status FROM application WHERE id = 1", String.class))
                .isEqualTo("ENROLLED");
    }

    @Test
    void a_hold_that_is_not_reactivated_ends_the_status_and_closes_the_period() {
        service.putOnHold(ANA, HoldGround.FINANCIAL, "02-1", LocalDate.now().minusDays(30), null, COUNCIL, "sovet");

        service.end(ANA, StudentEndReason.NOT_REACTIVATED, null, COUNCIL, "sovet");

        assertThat(status(ANA)).isEqualTo("ENDED");
        assertThat(service.detail(ANA, COUNCIL, "sovet").holds()).singleElement()
                .satisfies(h -> assertThat(h.getEndedOn()).isEqualTo(LocalDate.now()));
    }

    @Test
    void an_ended_status_is_final() {
        service.end(BOJAN, StudentEndReason.DEADLINE_EXPIRED, null, COUNCIL, "sovet");

        assertThatThrownBy(() -> service.resume(BOJAN, null, null, COUNCIL, "sovet"))
                .hasMessage("students.error.wrongStatus");
        assertThatThrownBy(() -> service.end(BOJAN, StudentEndReason.BY_LAW, "again", COUNCIL, "sovet"))
                .hasMessage("students.error.ended");
        assertThatThrownBy(() -> service.extendDeadline(BOJAN, 6, "02-1", COUNCIL, "sovet"))
                .hasMessage("students.error.ended");
        assertThat(status(BOJAN)).isEqualTo("ENDED");
    }

    // ---- V35's guard, without the service ---------------------------------------

    private void asCouncil(String sql) {
        // The settings are transaction-scoped, so they and the UPDATE must share one.
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.queryForObject("SELECT set_config('app.actor_role', 'SP_COUNCIL', true)", String.class);
            jdbc.queryForObject("SELECT set_config('app.actor_user', 'sovet', true)", String.class);
            jdbc.update(sql);
        });
    }

    /**
     * V35 {@code doctoral_student_status_guard_tg}, with {@code doctoral_student_status_ck},
     * {@code doctoral_student_ended_reason_ck}, {@code doctoral_student_ended_shape_ck},
     * {@code doctoral_student_status_change_student_fk} and
     * {@code doctoral_student_status_change_no_self_ck}.
     */
    @Test
    void the_database_refuses_a_status_change_that_names_nobody_or_is_not_a_legal_move() {
        // No actor: every change records one.
        assertThatThrownBy(() -> jdbc.update("UPDATE doctoral_student SET academic_status = 'INTERRUPTED' WHERE id = 1"))
                .hasMessageContaining("app.actor_role");
        // A status that does not exist; an ending without a reason; a reason without an ending.
        for (String set : List.of("academic_status = 'GRADUATED'", "academic_status = 'ENDED'",
                "ended_reason = 'BY_LAW'", "academic_status = 'ENDED', ended_reason = 'BORED'")) {
            assertThatThrownBy(() -> asCouncil("UPDATE doctoral_student SET " + set + " WHERE id = 1"))
                    .as(set).isInstanceOf(DataAccessException.class);
        }
        // On hold only by a recorded decision.
        assertThatThrownBy(() -> asCouncil("UPDATE doctoral_student SET academic_status = 'ON_HOLD' WHERE id = 1"))
                .hasMessageContaining("Art. 77(3)");
        // No move between прекин and мирување, and an open мирување cannot be walked away from.
        asCouncil("UPDATE doctoral_student SET academic_status = 'INTERRUPTED' WHERE id = 1");
        assertThatThrownBy(() -> asCouncil("UPDATE doctoral_student SET academic_status = 'ON_HOLD' WHERE id = 1"))
                .hasMessageContaining("illegal student status change");
        service.putOnHold(BOJAN, HoldGround.FAMILY, "02-1", LocalDate.now(), null, COUNCIL, "sovet");
        assertThatThrownBy(() -> asCouncil("UPDATE doctoral_student SET academic_status = 'ENROLLED_DOCTORAL' WHERE id = 2"))
                .hasMessageContaining("must be closed");
        // Ended is final, and its reason is not rewritten afterwards.
        asCouncil("UPDATE doctoral_student SET academic_status = 'ENDED', ended_reason = 'BY_LAW' WHERE id = 1");
        assertThatThrownBy(() -> asCouncil(
                "UPDATE doctoral_student SET academic_status = 'ENROLLED_DOCTORAL', ended_reason = NULL WHERE id = 1"))
                .hasMessageContaining("Art. 76(4)");
        assertThatThrownBy(() -> jdbc.update("UPDATE doctoral_student SET ended_reason = 'DEADLINE_EXPIRED' WHERE id = 1"))
                .hasMessageContaining("cannot be rewritten");

        // Every change that did go through left a row: the trail is the database's own.
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM doctoral_student_status_change WHERE doctoral_student_id = 1", Integer.class))
                .isEqualTo(2);
        // …which is also why that досие can no longer be deleted.
        assertThatThrownBy(() -> jdbc.update("DELETE FROM doctoral_student WHERE id = 1"))
                .hasMessageContaining("doctoral_student_status_change_student_fk");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO doctoral_student_status_change (doctoral_student_id, from_status, to_status, actor_role, actor_user)
                VALUES (2, 'ON_HOLD', 'ON_HOLD', 'SP_COUNCIL', 'sovet')
                """)).hasMessageContaining("doctoral_student_status_change_no_self_ck");
    }

    // ---- TX.8 meets RC.15 --------------------------------------------------------

    @Test
    void an_enrollment_whose_student_status_has_been_decided_on_cannot_be_undone() {
        service.extendDeadline(ANA, 6, "02-1", COUNCIL, "sovet");
        assertThatThrownBy(() -> admin.undoEnrollment(1L, "admin", "mistake"))
                .hasMessage("admin.undo.error.hasHistory");

        service.interrupt(BOJAN, null, COUNCIL, "sovet");
        service.resume(BOJAN, null, null, COUNCIL, "sovet");   // studying again, but with a history
        assertThatThrownBy(() -> admin.undoEnrollment(2L, "admin", "mistake"))
                .hasMessage("admin.undo.error.hasHistory");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM doctoral_student", Integer.class)).isEqualTo(2);
    }
}
