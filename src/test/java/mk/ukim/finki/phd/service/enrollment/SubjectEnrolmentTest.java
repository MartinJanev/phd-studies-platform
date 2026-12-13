package mk.ukim.finki.phd.service.enrollment;

import mk.ukim.finki.phd.model.enrollment.CrossProgrammeReview;
import mk.ukim.finki.phd.model.enrollment.CrossProgrammeReview.Outcome;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.enrollment.CrossProgrammeReviewRepository.OpenCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Slice 6 — the mentor picks a candidate's subjects and signs them.
 *
 * <p>Covers the service's own refusals and, separately, proves each V24/V25
 * constraint fires in the database: the constraints are the deliverable, so one
 * that is never asserted to reject is unverified.
 *
 * <p>Not {@code @Transactional} — the constraint triggers must commit.
 */
@SpringBootTest
@Testcontainers
class SubjectEnrolmentTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    private static final long ACCEPTED = 1L;      // FINAL_ACCEPTED, mentor = biljana
    private static final long NOT_ACCEPTED = 2L;  // SUBMITTED, mentor = biljana
    private static final String MENTOR = "biljana";
    private static final String OTHER_MENTOR = "goran";

    // Courses seeded below, chosen so the teacher sets are known exactly.
    private static final long CORE_1 = 101L;    // Етика
    private static final long CORE_2 = 102L;    // Методологија
    private static final long GENERIC_1 = 111L; // teacher 1
    private static final long GENERIC_2 = 112L; // teacher 7
    private static final long KNI_A = 201L;   // teacher 1
    private static final long KNI_B = 202L;   // teacher 2
    private static final long KNI_C = 203L;   // teacher 3
    private static final long KNI_D = 204L;   // teacher 1
    private static final long KNI_E = 205L;   // teacher 1
    private static final long INF_A = 301L;   // teacher 4
    private static final long INF_B = 302L;   // teacher 5
    private static final long INF_C = 303L;   // teacher 6
    private static final long SEM2_ONLY = 401L;

    @Autowired SubjectEnrolmentService subjects;
    @Autowired CrossProgrammeReviewService councilReviews;
    @Autowired JdbcTemplate jdbc;
    @Autowired javax.sql.DataSource dataSource;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE student_course_enrolment, course_teacher, course,
                     call_study_program_mentor, mentor_consent, application,
                     call_study_program, candidate, call, app_user, mentor, professor,
                     study_program RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'KNI','Компјутерски науки','CSE',3,180);

            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, selection_criteria)
            VALUES (1,'2026/2027','Конкурс','Call','ACTIVE', DATE '2026-03-01', DATE '2026-10-01',
                    TIMESTAMPTZ '2026-04-30 23:59+02', TIMESTAMPTZ '2026-05-15 12:00+02',
                    TIMESTAMPTZ '2026-05-25 23:59+02', TIMESTAMPTZ '2026-06-10 12:00+02',
                    TIMESTAMPTZ '2026-09-15 23:59+02', 'Просек.');

            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2');

            INSERT INTO professor (id, first_name, last_name, email) VALUES
              (1,'Прв','Наставник','p1@finki.mk'),
              (2,'Втор','Наставник','p2@finki.mk'),
              (3,'Трет','Наставник','p3@finki.mk'),
              (4,'Четврти','Наставник','p4@finki.mk'),
              (5,'Петти','Наставник','p5@finki.mk'),
              (6,'Шести','Наставник','p6@finki.mk'),
              (7,'Друг','Ментор','p7@finki.mk');

            INSERT INTO mentor (id, professor_id, active) VALUES (1,1,TRUE), (2,7,TRUE);
            -- History: this конкурс's рок за пријавување is over, and V47 closes the list
            -- then (Art. 46(2)). A fixture writes it with the documented hatch.
            SET app.admin_override = 'true';
            INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots)
            VALUES (1,1,5), (1,2,5);
            RESET app.admin_override;

            INSERT INTO app_user (username, password_hash, full_name, email, role, active, can_act_as_any_role, mentor_id)
            VALUES ('biljana','x','Ментор','m1@finki.mk','MENTOR',TRUE,FALSE,1),
                   ('goran','x','Друг ментор','m2@finki.mk','MENTOR',TRUE,FALSE,2);

            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number) VALUES
              (1,'Ана','Стојанова','ana@example.mk', DATE '1998-04-12','MK','NATIONAL_ID','1204998455012'),
              (2,'Марко','Петров','marko@example.mk', DATE '1997-02-03','MK','NATIONAL_ID','0302997455011');

            -- A non-DRAFT application must carry both a code and submitted_at
            -- (application_submitted_shape_ck, V1).
            INSERT INTO application (id, candidate_id, call_study_program_id, status, proposed_mentor_id,
                                     application_code, submitted_at)
            VALUES (1,1,1,'FINAL_ACCEPTED',1,'KNI-001', TIMESTAMPTZ '2026-04-01 10:00+02'),
                   (2,2,1,'SUBMITTED',1,'KNI-002', TIMESTAMPTZ '2026-04-01 10:00+02');

            -- Courses with known teacher sets, so each rule can be driven exactly.
            INSERT INTO course (id, code, name, ects, catalogue, mandatory, semester_min, semester_max) VALUES
              (101,'ДОК-Г1','Етика',3,'CORE',TRUE,1,1),
              (102,'ДОК-Г2','Методологија',3,'CORE',TRUE,1,1),
              (111,'ДОК-Г3','Генерички А',6,'GENERIC',FALSE,1,1),
              (112,'ДОК-Г4','Генерички Б',6,'GENERIC',FALSE,1,1),
              (201,'КНИ-А','КНИ А',6,'KNI',FALSE,1,2),
              (202,'КНИ-Б','КНИ Б',6,'KNI',FALSE,1,2),
              (203,'КНИ-В','КНИ В',6,'KNI',FALSE,1,2),
              (204,'КНИ-Г','КНИ Г',6,'KNI',FALSE,1,2),
              (205,'КНИ-Д','КНИ Д',6,'KNI',FALSE,1,2),
              (301,'ИНФ-А','ИНФ А',6,'INF',FALSE,1,2),
              (302,'ИНФ-Б','ИНФ Б',6,'INF',FALSE,1,2),
              (303,'ИНФ-В','ИНФ В',6,'INF',FALSE,1,2),
              (401,'СЕМ2','Само втор семестар',6,'KNI',FALSE,2,2);

            INSERT INTO course_teacher (course_id, professor_id, load_pct) VALUES
              (101,1,100), (102,2,100), (111,1,100), (112,7,100),
              (201,1,100), (202,2,100), (203,3,100), (204,1,100), (205,1,100),
              (301,4,100), (302,5,100), (303,6,100), (401,2,100);
            """);
    }

    private long enrolmentId(long courseId) {
        return jdbc.queryForObject(
                "SELECT id FROM student_course_enrolment WHERE application_id=? AND course_id=?",
                Long.class, ACCEPTED, courseId);
    }

    /**
     * The smallest signable selection. Art. 34(1): both mandatory courses, one generic, five
     * advanced. Semester I is exactly 30 ECTS (Art. 74(1)), semester II carries the other two.
     * Teacher 1 has the generic course and two advanced ones, which Art. 38(3) allows.
     */
    private void chooseAFullSelection() {
        subjects.addCourse(ACCEPTED, CORE_1, (short) 1, MENTOR);      // 3
        subjects.addCourse(ACCEPTED, CORE_2, (short) 1, MENTOR);      // 3
        subjects.addCourse(ACCEPTED, GENERIC_1, (short) 1, MENTOR);   // 6
        subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);       // 6
        subjects.addCourse(ACCEPTED, KNI_B, (short) 1, MENTOR);       // 6
        subjects.addCourse(ACCEPTED, KNI_C, (short) 1, MENTOR);       // 6  = 30
        subjects.addCourse(ACCEPTED, KNI_D, (short) 2, MENTOR);
        subjects.addCourse(ACCEPTED, INF_A, (short) 2, MENTOR);
    }

    @Nested
    @DisplayName("Who may act, and from when")
    class Authorisation {

        @Test
        void the_candidates_own_mentor_may_pick_subjects() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);

            assertThat(subjects.selectionFor(ACCEPTED, MENTOR).semesters().get(0).subjects()).hasSize(1);
        }

        @Test
        void another_mentor_may_not_touch_the_selection() {
            assertThatThrownBy(() -> subjects.addCourse(ACCEPTED, KNI_A, (short) 1, OTHER_MENTOR))
                    .isInstanceOf(AccessDeniedException.class);
        }

        @Test
        void another_mentor_may_not_even_read_the_selection() {
            assertThatThrownBy(() -> subjects.selectionFor(ACCEPTED, OTHER_MENTOR))
                    .isInstanceOf(AccessDeniedException.class);
        }

        @Test
        void subjects_cannot_be_picked_before_the_конечна_листа() {
            assertThatThrownBy(() -> subjects.addCourse(NOT_ACCEPTED, KNI_A, (short) 1, MENTOR))
                    .hasMessageContaining("not-on-final-list");
        }

        @Test
        void the_database_refuses_it_too_even_when_the_service_is_bypassed() {
            // The gate is a V24 trigger, so a direct INSERT is refused as well —
            // that is what makes it unbypassable.
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO student_course_enrolment
                        (application_id, course_id, semester, academic_year, selected_by)
                    VALUES (?,?,1,'2026/2027','biljana')
                    """, NOT_ACCEPTED, KNI_A))
                    .hasMessageContaining("конечна листа");
        }
    }

    @Nested
    @DisplayName("Picking subjects")
    class Picking {

        @Test
        void the_same_subject_cannot_be_taken_twice() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);

            assertThatThrownBy(() -> subjects.addCourse(ACCEPTED, KNI_A, (short) 2, MENTOR))
                    .hasMessageContaining("already-chosen");
        }

        @Test
        void the_database_enforces_that_uniqueness_too() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);

            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO student_course_enrolment
                        (application_id, course_id, semester, academic_year, selected_by)
                    VALUES (?,?,2,'2026/2027','biljana')
                    """, ACCEPTED, KNI_A))
                    .hasMessageContaining("sce_application_course_uq");
        }

        @Test
        void a_subject_cannot_be_filed_under_a_semester_it_is_not_offered_in() {
            assertThatThrownBy(() -> subjects.addCourse(ACCEPTED, SEM2_ONLY, (short) 1, MENTOR))
                    .hasMessageContaining("wrong-semester");
        }

        @Test
        void the_database_refuses_the_wrong_semester_too() {
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO student_course_enrolment
                        (application_id, course_id, semester, academic_year, selected_by)
                    VALUES (?,?,1,'2026/2027','biljana')
                    """, ACCEPTED, SEM2_ONLY))
                    .hasMessageContaining("offered in semesters");
        }

        @Test
        void only_semesters_one_and_two_exist() {
            // Табела 6.1: semesters III–VI carry activities, never courses.
            //
            // Two guards cover this — sce_semester_ck and the semester-range trigger —
            // and the trigger is the one that speaks, because Postgres runs BEFORE
            // triggers ahead of CHECK constraints. Asserting the trigger's message would
            // hide the CHECK, so this asserts only that the row is refused; the CHECK is
            // pinned separately below.
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO student_course_enrolment
                        (application_id, course_id, semester, academic_year, selected_by)
                    VALUES (?,?,3,'2026/2027','biljana')
                    """, ACCEPTED, KNI_A))
                    .hasMessageContaining("not 3");
        }

        @Test
        void the_semester_check_constraint_itself_rejects_an_out_of_range_value() {
            // Reached by disabling the trigger, so sce_semester_ck is proven to fire on
            // its own rather than being shadowed forever by the trigger above.
            jdbc.execute("ALTER TABLE student_course_enrolment DISABLE TRIGGER sce_course_offered_in_semester_trg");
            try {
                assertThatThrownBy(() -> jdbc.update("""
                        INSERT INTO student_course_enrolment
                            (application_id, course_id, semester, academic_year, selected_by)
                        VALUES (?,?,7,'2026/2027','biljana')
                        """, ACCEPTED, KNI_A))
                        .hasMessageContaining("sce_semester_ck");
            } finally {
                jdbc.execute("ALTER TABLE student_course_enrolment ENABLE TRIGGER sce_course_offered_in_semester_trg");
            }
        }

        @Test
        void the_academic_year_must_have_the_shape_the_screen_shows() {
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO student_course_enrolment
                        (application_id, course_id, semester, academic_year, selected_by)
                    VALUES (?,?,1,'2026','biljana')
                    """, ACCEPTED, KNI_A))
                    .hasMessageContaining("sce_academic_year_ck");
        }

        @Test
        void an_unsigned_subject_can_be_removed() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);
            subjects.removeCourse(ACCEPTED, KNI_A, MENTOR);

            assertThat(subjects.selectionFor(ACCEPTED, MENTOR).semesters().get(0).subjects()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Rule 2 and 3 — the upper bounds, refused as the subject is added")
    class UpperBounds {

        @Test
        void a_teacher_may_carry_two_of_the_candidates_electives() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, KNI_D, (short) 1, MENTOR);   // same teacher 1

            assertThat(subjects.selectionFor(ACCEPTED, MENTOR).rules().respectsPerTeacherLimit()).isTrue();
        }

        @Test
        void a_third_subject_for_the_same_teacher_is_refused() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, KNI_D, (short) 1, MENTOR);

            assertThatThrownBy(() -> subjects.addCourse(ACCEPTED, KNI_E, (short) 1, MENTOR))
                    .hasMessageContaining("teacher-over-limit");
        }

        /**
         * TX.14: two picks racing for the last place under the per-teacher bound. Each
         * transaction counts before the other commits, so without a lock both saw two of
         * teacher 1's subjects and both committed — three in all. V30 serialises picks per
         * candidate, so the second waits for the first and then counts it.
         */
        @Test
        void two_concurrent_picks_cannot_both_slip_under_the_per_teacher_limit() throws Exception {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);   // teacher 1, committed
            String insert = """
                    INSERT INTO student_course_enrolment
                        (application_id, course_id, semester, academic_year, selected_by)
                    VALUES (?,?,1,'2026/2027','biljana')
                    """;

            try (java.sql.Connection first = dataSource.getConnection();
                 java.sql.Connection second = dataSource.getConnection()) {
                first.setAutoCommit(false);
                second.setAutoCommit(false);
                try (var ps = first.prepareStatement(insert)) {
                    ps.setLong(1, ACCEPTED); ps.setLong(2, KNI_D); ps.executeUpdate();
                }
                var secondPick = java.util.concurrent.CompletableFuture.runAsync(() -> {
                    try (var ps = second.prepareStatement(insert)) {
                        ps.setLong(1, ACCEPTED); ps.setLong(2, KNI_E); ps.executeUpdate();
                        second.commit();
                    } catch (java.sql.SQLException e) {
                        throw new java.util.concurrent.CompletionException(e);
                    }
                });
                Thread.sleep(500);   // let the second pick reach the database while the first is open
                first.commit();

                assertThatThrownBy(() -> secondPick.get(10, java.util.concurrent.TimeUnit.SECONDS))
                        .hasMessageContaining("најмногу 2 изборни предмети");
                second.rollback();
            }
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM student_course_enrolment WHERE application_id = ?",
                    Integer.class, ACCEPTED)).isEqualTo(2);
        }

        @Test
        void the_database_refuses_the_third_one_too() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, KNI_D, (short) 1, MENTOR);

            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO student_course_enrolment
                        (application_id, course_id, semester, academic_year, selected_by)
                    VALUES (?,?,1,'2026/2027','biljana')
                    """, ACCEPTED, KNI_E))
                    .hasMessageContaining("најмногу 2 изборни предмети");
        }

        @Test
        void two_subjects_from_the_other_programme_are_allowed() {
            subjects.addCourse(ACCEPTED, INF_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, INF_B, (short) 1, MENTOR);

            assertThat(subjects.selectionFor(ACCEPTED, MENTOR).rules().fromOtherProgram()).isEqualTo(2);
        }

        @Test
        void a_third_one_from_the_other_programme_is_refused() {
            subjects.addCourse(ACCEPTED, INF_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, INF_B, (short) 1, MENTOR);

            assertThatThrownBy(() -> subjects.addCourse(ACCEPTED, INF_C, (short) 1, MENTOR))
                    .hasMessageContaining("too-many-other-program");
        }

        @Test
        void the_database_refuses_that_third_one_too() {
            subjects.addCourse(ACCEPTED, INF_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, INF_B, (short) 1, MENTOR);

            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO student_course_enrolment
                        (application_id, course_id, semester, academic_year, selected_by)
                    VALUES (?,?,1,'2026/2027','biljana')
                    """, ACCEPTED, INF_C))
                    .hasMessageContaining("друга студиска програма");
        }

        @Test
        void a_blocked_course_is_marked_in_the_picker_with_its_reason() {
            subjects.addCourse(ACCEPTED, INF_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, INF_B, (short) 1, MENTOR);

            var infGroup = subjects.selectionFor(ACCEPTED, MENTOR).available().stream()
                    .filter(g -> g.catalogue().equals("INF")).findFirst().orElseThrow();

            assertThat(infGroup.courses()).allMatch(c -> c.blocked()
                    && c.blockedReasonKey().equals("subject.error.too-many-other-program"));
        }
    }

    @Nested
    @DisplayName("Rule 1 — at least three teachers, checked when signing")
    class SigningRequiresThreeTeachers {

        @Test
        void signing_is_refused_with_only_two_teachers() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, KNI_B, (short) 1, MENTOR);

            assertThatThrownBy(() -> subjects.sign(enrolmentId(KNI_A), MENTOR))
                    .hasMessageContaining("too-few-teachers");
        }

        @Test
        void the_database_refuses_that_signature_too() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, KNI_B, (short) 1, MENTOR);

            assertThatThrownBy(() -> jdbc.update(
                    "UPDATE student_course_enrolment SET signed_by='biljana', signed_at=now() WHERE id=?",
                    enrolmentId(KNI_A)))
                    .hasMessageContaining("минимум 3 различни наставници");
        }

        @Test
        void signing_succeeds_once_a_third_teacher_is_present() {
            chooseAFullSelection();
            subjects.sign(enrolmentId(KNI_A), MENTOR);

            var signed = subjects.selectionFor(ACCEPTED, MENTOR).semesters().get(0).subjects().stream()
                    .filter(s -> s.courseId().equals(KNI_A)).findFirst().orElseThrow();
            assertThat(signed.signed()).isTrue();
            assertThat(signed.signedBy()).isEqualTo(MENTOR);
        }

        /** Signing touches only the signature; a course retired after it was picked must not block it. */
        @Test
        void a_subject_can_still_be_signed_after_its_course_is_deactivated() {
            chooseAFullSelection();
            jdbc.update("UPDATE course SET active = FALSE WHERE id = ?", KNI_A);

            subjects.sign(enrolmentId(KNI_A), MENTOR);

            assertThat(subjects.selectionFor(ACCEPTED, MENTOR).anySigned()).isTrue();
        }

        @Test
        void an_inactive_course_still_cannot_be_picked() {
            jdbc.update("UPDATE course SET active = FALSE WHERE id = ?", KNI_A);

            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO student_course_enrolment
                        (application_id, course_id, semester, academic_year, selected_by)
                    VALUES (?,?,1,'2026/2027','biljana')
                    """, ACCEPTED, KNI_A))
                    .hasMessageContaining("is not active");
        }

        @Test
        void sign_all_signs_every_outstanding_subject_at_once() {
            chooseAFullSelection();
            subjects.signAll(ACCEPTED, MENTOR);

            assertThat(subjects.selectionFor(ACCEPTED, MENTOR).anyUnsigned()).isFalse();
        }

        @Test
        void sign_all_refuses_when_there_is_nothing_left_to_sign() {
            chooseAFullSelection();
            subjects.signAll(ACCEPTED, MENTOR);

            assertThatThrownBy(() -> subjects.signAll(ACCEPTED, MENTOR))
                    .hasMessageContaining("nothing-to-sign");
        }
    }

    @Nested
    @DisplayName("A signature freezes the row")
    class SignedIsFrozen {

        @Test
        void a_signed_subject_cannot_be_removed_through_the_service() {
            chooseAFullSelection();
            subjects.sign(enrolmentId(KNI_A), MENTOR);

            assertThatThrownBy(() -> subjects.removeCourse(ACCEPTED, KNI_A, MENTOR))
                    .hasMessageContaining("signed-frozen");
        }

        @Test
        void the_database_refuses_to_delete_it_either() {
            chooseAFullSelection();
            subjects.sign(enrolmentId(KNI_A), MENTOR);

            assertThatThrownBy(() -> jdbc.update(
                    "DELETE FROM student_course_enrolment WHERE id=?", enrolmentId(KNI_A)))
                    .hasMessageContaining("cannot be removed");
        }

        @Test
        void the_database_refuses_to_move_a_signed_subject() {
            chooseAFullSelection();
            subjects.sign(enrolmentId(KNI_A), MENTOR);

            assertThatThrownBy(() -> jdbc.update(
                    "UPDATE student_course_enrolment SET semester=2 WHERE id=?", enrolmentId(KNI_A)))
                    .hasMessageContaining("cannot be changed");
        }

        @Test
        void withdrawing_the_signature_unfreezes_it() {
            chooseAFullSelection();
            long id = enrolmentId(KNI_A);
            subjects.sign(id, MENTOR);
            subjects.withdrawSignature(id, MENTOR);

            subjects.removeCourse(ACCEPTED, KNI_A, MENTOR);
            assertThat(subjects.selectionFor(ACCEPTED, MENTOR).anySigned()).isFalse();
        }

        @Test
        void a_half_recorded_signature_is_impossible() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);

            assertThatThrownBy(() -> jdbc.update(
                    "UPDATE student_course_enrolment SET signed_by='biljana' WHERE id=?", enrolmentId(KNI_A)))
                    .hasMessageContaining("sce_signature_ck");
        }
    }

    @Nested
    @DisplayName("Art. 38(3) — generic courses are not counted per teacher")
    class GenericCoursesPerTeacher {

        @Test
        void a_teacher_may_carry_the_generic_course_and_two_advanced_ones() {
            subjects.addCourse(ACCEPTED, GENERIC_1, (short) 1, MENTOR);   // teacher 1
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);       // teacher 1
            subjects.addCourse(ACCEPTED, KNI_D, (short) 1, MENTOR);       // teacher 1

            assertThat(subjects.selectionFor(ACCEPTED, MENTOR).rules().respectsPerTeacherLimit()).isTrue();
        }

        @Test
        void the_database_counts_them_the_same_way() {
            // sce_selection_upper_bounds_trg, as V41 replaced its function
            jdbc.update("""
                    INSERT INTO student_course_enrolment (application_id, course_id, semester, academic_year, selected_by)
                    VALUES (?,?,1,'2026/2027','biljana'), (?,?,1,'2026/2027','biljana'), (?,?,1,'2026/2027','biljana')
                    """, ACCEPTED, GENERIC_1, ACCEPTED, KNI_A, ACCEPTED, KNI_D);

            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM student_course_enrolment WHERE application_id = ?",
                    Integer.class, ACCEPTED)).isEqualTo(3);
        }
    }

    @Nested
    @DisplayName("Art. 34(1) and Art. 74(1) — the structure and the semester cap")
    class StructureAndSemesterCap {

        @Test
        void a_semester_cannot_go_above_thirty_ects() {
            chooseAFullSelection();   // semester I is at 30

            assertThatThrownBy(() -> subjects.addCourse(ACCEPTED, KNI_E, (short) 1, MENTOR))
                    .hasMessage("subject.error.semester-cap");
        }

        @Test
        void the_database_refuses_it_too() {
            chooseAFullSelection();

            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO student_course_enrolment (application_id, course_id, semester, academic_year, selected_by)
                    VALUES (?,?,1,'2026/2027','biljana')
                    """, ACCEPTED, KNI_E))
                    .hasMessageContaining("чл. 74");
        }

        @Test
        void a_second_generic_course_is_refused() {
            subjects.addCourse(ACCEPTED, GENERIC_1, (short) 1, MENTOR);

            assertThatThrownBy(() -> subjects.addCourse(ACCEPTED, GENERIC_2, (short) 1, MENTOR))
                    .hasMessage("subject.error.structure-exceeded");
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO student_course_enrolment (application_id, course_id, semester, academic_year, selected_by)
                    VALUES (?,?,1,'2026/2027','biljana')
                    """, ACCEPTED, GENERIC_2))
                    .hasMessageContaining("генерички");
        }

        @Test
        void a_selection_without_the_full_structure_cannot_be_signed() {
            // Three teachers, so rule 1 holds — but no Методологија, no generic course, and
            // only three advanced ones.
            subjects.addCourse(ACCEPTED, CORE_1, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, KNI_B, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, KNI_C, (short) 1, MENTOR);

            assertThatThrownBy(() -> subjects.signAll(ACCEPTED, MENTOR))
                    .hasMessage("subject.error.incomplete");
        }

        @Test
        void the_database_refuses_that_signature_too() {
            subjects.addCourse(ACCEPTED, CORE_1, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, KNI_B, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, KNI_C, (short) 1, MENTOR);

            // sce_structure_on_sign_trg
            assertThatThrownBy(() -> jdbc.update(
                    "UPDATE student_course_enrolment SET signed_by='biljana', signed_at=now() WHERE id=?",
                    enrolmentId(KNI_A)))
                    .hasMessageContaining("чл. 34");
        }

        @Test
        void the_full_structure_signs() {
            chooseAFullSelection();
            subjects.signAll(ACCEPTED, MENTOR);

            assertThat(subjects.selectionFor(ACCEPTED, MENTOR).anyUnsigned()).isFalse();
        }
    }

    @Nested
    @DisplayName("Art. 37(3)-(4) — after enrollment a signed choice changes only on request")
    class FrozenAfterEnrollment {

        /**
         * Staging only: the real path to ENROLLED (three signatures, an open window, a
         * досие) is not what this test is about, so the row is moved with triggers off.
         */
        private void enrol() {
            jdbc.execute("""
                    SET session_replication_role = replica;
                    UPDATE application SET status = 'ENROLLED' WHERE id = 1;
                    SET session_replication_role = origin;
                    """);
        }

        @Test
        void the_mentor_cannot_withdraw_a_signature_once_the_student_is_enrolled() {
            chooseAFullSelection();
            subjects.signAll(ACCEPTED, MENTOR);
            enrol();

            assertThatThrownBy(() -> subjects.withdrawSignature(enrolmentId(KNI_A), MENTOR))
                    .hasMessage("subject.error.enrolled-frozen");
        }

        @Test
        void nor_by_hand() {
            chooseAFullSelection();
            subjects.signAll(ACCEPTED, MENTOR);
            enrol();

            // sce_unsign_after_enrollment_tg
            assertThatThrownBy(() -> jdbc.update(
                    "UPDATE student_course_enrolment SET signed_by = NULL, signed_at = NULL WHERE id = ?",
                    enrolmentId(KNI_A)))
                    .hasMessageContaining("чл. 37");
        }

        @Test
        void an_unfinished_selection_can_still_be_completed_after_enrollment() {
            // Completing the choice is not changing it: nothing was signed yet.
            subjects.addCourse(ACCEPTED, CORE_1, (short) 1, MENTOR);
            enrol();

            subjects.addCourse(ACCEPTED, CORE_2, (short) 1, MENTOR);
            subjects.removeCourse(ACCEPTED, CORE_2, MENTOR);
        }
    }

    @Nested
    @DisplayName("What the screen shows")
    class ViewModel {

        @Test
        void credits_are_totalled_per_semester_against_the_thirty_ects_target() {
            subjects.addCourse(ACCEPTED, CORE_1, (short) 1, MENTOR);   // 3
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);    // 6

            var semesterOne = subjects.selectionFor(ACCEPTED, MENTOR).semesters().get(0);
            assertThat(semesterOne.ects()).isEqualByComparingTo("9.00");
            assertThat(semesterOne.ectsTarget()).isEqualByComparingTo("30.00");
            assertThat(semesterOne.complete()).isFalse();
        }

        @Test
        void the_professor_column_is_populated() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);

            var row = subjects.selectionFor(ACCEPTED, MENTOR).semesters().get(0).subjects().get(0);
            assertThat(row.teachers()).containsExactly("Прв Наставник");
        }

        @Test
        void an_already_chosen_subject_disappears_from_the_picker() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);

            var kniGroup = subjects.selectionFor(ACCEPTED, MENTOR).available().stream()
                    .filter(g -> g.catalogue().equals("KNI")).findFirst().orElseThrow();
            assertThat(kniGroup.courses()).noneMatch(c -> c.course().getId().equals(KNI_A));
        }

        @Test
        void a_selection_from_the_other_programme_is_flagged_for_council_review() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, KNI_B, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, INF_A, (short) 1, MENTOR);

            var selection = subjects.selectionFor(ACCEPTED, MENTOR);
            assertThat(selection.rules().needsCouncilReview()).isTrue();
            // Rule 4 obliges the Совет to review; it is not among what blocks signing.
            assertThat(selection.rules().respectsOtherProgramLimit()).isTrue();
        }

        @Test
        void the_council_review_view_lists_the_application() {
            subjects.addCourse(ACCEPTED, INF_A, (short) 1, MENTOR);

            Long flagged = jdbc.queryForObject(
                    "SELECT count(*) FROM selection_needing_council_review WHERE application_id=?",
                    Long.class, ACCEPTED);
            assertThat(flagged).isEqualTo(1L);
        }
    }

    /** T6.8 (V72): the совет acts on what rule 4 surfaces. */
    @Nested
    @DisplayName("Rule 4 — the совет's review")
    class CouncilReview {

        private static final String COUNCIL = "sovet";

        private void review(Outcome outcome, String note, Long... seen) {
            councilReviews.record(ACCEPTED, outcome, note, List.of(seen), ActorRole.SP_COUNCIL, COUNCIL);
        }

        private List<Long> waiting() {
            return councilReviews.awaiting(ActorRole.SP_COUNCIL, COUNCIL).stream()
                    .map(OpenCase::getApplicationId).toList();
        }

        private CrossProgrammeReview shownToTheMentor() {
            return subjects.selectionFor(ACCEPTED, MENTOR).councilReview();
        }

        @Test
        void a_selection_without_a_foreign_subject_is_not_the_councils_business() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);

            assertThat(waiting()).isEmpty();
            assertThatThrownBy(() -> review(Outcome.NO_OVERLAP, null, KNI_A)).hasMessage("crossReview.error.notOpen");
        }

        @Test
        void the_review_is_recorded_closes_the_case_and_reaches_the_mentor() {
            subjects.addCourse(ACCEPTED, CORE_1, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, INF_A, (short) 1, MENTOR);
            assertThat(waiting()).containsExactly(ACCEPTED);
            assertThat(shownToTheMentor()).isNull();

            var detail = councilReviews.detail(ACCEPTED, ActorRole.SP_COUNCIL, COUNCIL);
            assertThat(detail.open()).isTrue();
            // The foreign subject first; Етика is mandatory, so it is nobody's choice.
            assertThat(detail.electives()).extracting(CrossProgrammeReviewService.Elective::courseId)
                    .containsExactly(INF_A, KNI_A);
            assertThat(detail.electives().get(0).teachers()).hasSize(1);

            review(Outcome.MEASURES, " Без темата за длабоко учење. ", KNI_A, INF_A);

            assertThat(waiting()).isEmpty();
            assertThat(shownToTheMentor()).satisfies(r -> {
                assertThat(r.hasMeasures()).isTrue();
                assertThat(r.getNote()).isEqualTo("Без темата за длабоко учење.");
                assertThat(r.getReviewedBy()).isEqualTo(COUNCIL);
                assertThat(r.getReviewedAt()).isNotNull();
            });
            var after = councilReviews.detail(ACCEPTED, ActorRole.SP_COUNCIL, COUNCIL);
            assertThat(after.open()).isFalse();
            assertThat(after.reviews()).singleElement().satisfies(r -> assertThat(r.getCourses()).hasSize(2));
            assertThat(councilReviews.reviewed(ActorRole.SP_COUNCIL, COUNCIL)).hasSize(1);
            assertThatThrownBy(() -> review(Outcome.NO_OVERLAP, null, KNI_A, INF_A))
                    .hasMessage("crossReview.error.notOpen");
        }

        @Test
        void an_added_subject_opens_the_case_again_and_a_removed_one_does_not() {
            subjects.addCourse(ACCEPTED, KNI_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, INF_A, (short) 1, MENTOR);
            review(Outcome.NO_OVERLAP, null, KNI_A, INF_A);

            subjects.removeCourse(ACCEPTED, KNI_A, MENTOR);
            assertThat(waiting()).isEmpty();

            subjects.addCourse(ACCEPTED, KNI_B, (short) 1, MENTOR);
            assertThat(waiting()).containsExactly(ACCEPTED);
            assertThat(shownToTheMentor()).isNull();
        }

        @Test
        void a_choice_changed_while_the_council_was_looking_is_not_reviewed_unseen() {
            subjects.addCourse(ACCEPTED, INF_A, (short) 1, MENTOR);
            subjects.addCourse(ACCEPTED, INF_B, (short) 1, MENTOR);

            assertThatThrownBy(() -> review(Outcome.NO_OVERLAP, null, INF_A)).hasMessage("crossReview.error.changed");
            assertThatThrownBy(() -> councilReviews.record(ACCEPTED, Outcome.NO_OVERLAP, null, null,
                    ActorRole.SP_COUNCIL, COUNCIL)).hasMessage("crossReview.error.changed");
            assertThat(waiting()).containsExactly(ACCEPTED);
        }

        @Test
        void measures_have_to_be_named() {
            subjects.addCourse(ACCEPTED, INF_A, (short) 1, MENTOR);

            assertThatThrownBy(() -> review(Outcome.MEASURES, "  ", INF_A))
                    .hasMessage("crossReview.error.measuresRequired");
        }

        @Test
        void the_mentor_signs_without_waiting_for_the_council() {
            chooseAFullSelection();

            subjects.signAll(ACCEPTED, MENTOR);

            assertThat(councilReviews.awaiting(ActorRole.SP_COUNCIL, COUNCIL)).singleElement()
                    .satisfies(open -> assertThat(open.getAnySigned()).isTrue());
        }

        @Test
        void only_the_council_records_a_review() {
            subjects.addCourse(ACCEPTED, INF_A, (short) 1, MENTOR);

            // An unrestricted role passes the programme check, so it is V72's guard that refuses.
            assertThatThrownBy(() -> councilReviews.record(ACCEPTED, Outcome.NO_OVERLAP, null, List.of(INF_A),
                    ActorRole.DOCTORAL_BOARD, "strucen"))
                    .hasStackTraceContaining("изборот го разгледува советот на студиската програма");
        }

        @Test
        void a_council_bound_to_a_programme_sees_and_reviews_only_that_one() {
            subjects.addCourse(ACCEPTED, INF_A, (short) 1, MENTOR);
            // V36: binding the совет to a programme is one row of data.
            jdbc.update("UPDATE actor_role SET programme_scoped = TRUE WHERE code = 'SP_COUNCIL'");
            try {
                assertThat(waiting()).isEmpty();
                assertThatThrownBy(() -> councilReviews.detail(ACCEPTED, ActorRole.SP_COUNCIL, COUNCIL))
                        .isInstanceOf(AccessDeniedException.class);
                assertThatThrownBy(() -> review(Outcome.NO_OVERLAP, null, INF_A))
                        .isInstanceOf(AccessDeniedException.class);
            } finally {
                jdbc.update("UPDATE actor_role SET programme_scoped = FALSE WHERE code = 'SP_COUNCIL'");
            }
        }
    }
}
