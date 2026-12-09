package mk.ukim.finki.phd.service.common;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import mk.ukim.finki.phd.model.enumerations.EnglishProofStatus;
import mk.ukim.finki.phd.model.enumerations.HumanDecision;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import mk.ukim.finki.phd.service.admission.AcademicReviewService;
import mk.ukim.finki.phd.service.admission.AdmissionListService;
import mk.ukim.finki.phd.service.enrollment.EnrollmentService;
import org.junit.jupiter.api.BeforeEach;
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

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * TX.9 / V36 — a координатор acts only on the study programmes assigned to them, against a
 * real PostgreSQL.
 *
 * <p>Two programmes on one конкурс, each with a candidature at the academic gate and one on
 * the конечна листа:
 * <pre>
 *   Информатика (1)  applications 1 (at the gate), 3 (FINAL_ACCEPTED)   координатор k.inf
 *   КНИ         (2)  applications 2 (at the gate), 4 (FINAL_ACCEPTED)   координатор k.kni
 * </pre>
 * {@code k.none} is a координатор with nothing assigned, {@code sovet} the совет (not
 * programme-scoped), and {@code admin} the role-switching demo account of V10.
 *
 * <p>Every refusal is tested twice where the database can see it: once through the service
 * ({@code AccessDeniedException}) and once underneath it, straight at the trigger.
 */
@SpringBootTest
@Testcontainers
class ProgrammeScopeTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    private static final ActorRole COORDINATOR = ActorRole.COORDINATOR;
    private static final ActorRole COUNCIL = ActorRole.SP_COUNCIL;
    private static final Long INF_APP = 1L, KNI_APP = 2L, INF_ACCEPTED = 3L, KNI_ACCEPTED = 4L;
    private static final Long INF_CSP = 1L, KNI_CSP = 2L;

    @Autowired ProgrammeAccess access;
    @Autowired AcademicReviewService academicReview;
    @Autowired AdmissionListService lists;
    @Autowired EnrollmentService enrollment;
    @Autowired ApplicationTransitionService transitions;
    @Autowired AdminService admin;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE admission_list_entry, admission_list, application_condition_result,
                     application_status_change, doctoral_student, study_contract_signature, study_contract,
                     mentor_consent, call_study_program_mentor, prior_education, application, app_user,
                     mentor, candidate, call_study_program, call, professor, study_program
            RESTART IDENTITY CASCADE
            """);
        // One test flips this; put it back so the order of the tests does not matter.
        jdbc.update("UPDATE actor_role SET programme_scoped = (code = 'COORDINATOR')");
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Информатика','Informatics',3,180),
                   (2,'KNI','Компјутерски науки','Computer Science',3,180);

            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (1,'2030/2031','Конкурс','Call','PUBLISHED', DATE '2030-03-01', DATE '2030-10-01',
                    TIMESTAMPTZ '2030-04-30 21:59Z', TIMESTAMPTZ '2030-05-15 10:00Z',
                    TIMESTAMPTZ '2030-05-25 21:59Z', TIMESTAMPTZ '2030-06-10 10:00Z',
                    TIMESTAMPTZ '2030-09-15 21:59Z','ФИНКИ, УКИМ','Просек и релевантност.');

            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2'),
                   (2,1,2,10,60000,300,360,8.00,'B2');

            INSERT INTO professor (id, first_name, last_name, email) VALUES (1,'M','Mentor','m@example.mk');
            INSERT INTO mentor (id, professor_id) VALUES (1,1);
            INSERT INTO call_study_program_mentor (call_study_program_id, mentor_id, slots)
            VALUES (1,1,5),(2,1,5);

            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ана','А','ana@example.mk', DATE '1998-04-12','MK','NATIONAL_ID','101'),
                   (2,'Бојан','Б','bojan@example.mk', DATE '1997-01-10','MK','NATIONAL_ID','102'),
                   (3,'Вера','В','vera@example.mk', DATE '1996-02-11','MK','NATIONAL_ID','103'),
                   (4,'Горан','Г','goran@example.mk', DATE '1995-03-12','MK','NATIONAL_ID','104'),
                   (5,'Демо','Админ','admin@example.mk', DATE '1990-01-01','MK','NATIONAL_ID','105');

            INSERT INTO app_user (id, username, password_hash, full_name, email, role, candidate_id, active,
                                  can_act_as_any_role)
            VALUES (1,'k.inf','x','Координатор ИНФ','k.inf@finki.mk','COORDINATOR',NULL,TRUE,FALSE),
                   (2,'k.kni','x','Координатор КНИ','k.kni@finki.mk','COORDINATOR',NULL,TRUE,FALSE),
                   (3,'k.none','x','Координатор без програма','k.none@finki.mk','COORDINATOR',NULL,TRUE,FALSE),
                   (4,'sovet','x','Совет','sovet@finki.mk','SP_COUNCIL',NULL,TRUE,FALSE),
                   (5,'admin','x','Демо админ','admin@example.mk','CANDIDATE',5,TRUE,TRUE),
                   (6,'vera','x','Вера В','vera@example.mk','CANDIDATE',3,TRUE,FALSE),
                   (7,'goran','x','Горан Г','goran@example.mk','CANDIDATE',4,TRUE,FALSE);
            SELECT setval(pg_get_serial_sequence('app_user','id'), 100);

            INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by)
            VALUES (1,1,'test'), (2,2,'test');

            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status,
                                     submitted_at, proposed_mentor_id)
            VALUES (1,1,1,'INF-0001','UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2030-04-20 10:00Z',NULL),
                   (2,2,2,'KNI-0002','UNDER_ACADEMIC_REVIEW', TIMESTAMPTZ '2030-04-21 10:00Z',NULL),
                   (3,3,1,'INF-0003','FINAL_ACCEPTED', TIMESTAMPTZ '2030-04-22 10:00Z',1),
                   (4,4,2,'KNI-0004','FINAL_ACCEPTED', TIMESTAMPTZ '2030-04-23 10:00Z',1);

            -- 1 and 2 clear every Art. 21 threshold, so deciding them is a clean → ELIGIBLE
            INSERT INTO prior_education (application_id, kind, institution, program_name, ects, gpa,
                                         taught_in_english, completed_on)
            VALUES (1,'FIRST_CYCLE','ФИНКИ','Софтверско инженерство',180,9.00,TRUE, DATE '2020-07-01'),
                   (1,'SECOND_CYCLE','ФИНКИ','Интелигентни системи',120,8.50,TRUE, DATE '2022-09-01'),
                   (2,'FIRST_CYCLE','ФИНКИ','Софтверско инженерство',180,9.00,TRUE, DATE '2020-07-01'),
                   (2,'SECOND_CYCLE','ФИНКИ','Интелигентни системи',120,8.50,TRUE, DATE '2022-09-01');
            """);
        enrollment.generateContract(INF_ACCEPTED, "vera", null);
        enrollment.generateContract(KNI_ACCEPTED, "goran", null);
    }

    // ---- who is bound to what ---------------------------------------------------

    @Test
    void a_coordinator_is_bound_to_the_assigned_programmes_and_nobody_else_is() {
        assertThat(access.scopeOf(COORDINATOR, "k.inf")).isEqualTo(ProgrammeScope.only(java.util.Set.of(1L)));
        // case-insensitive, like the login
        assertThat(access.scopeOf(COORDINATOR, "K.INF").covers(1L)).isTrue();

        // deny by default: nothing assigned, or not an account at all, is nothing
        assertThat(access.scopeOf(COORDINATOR, "k.none").studyProgramIds()).isEmpty();
        assertThat(access.scopeOf(COORDINATOR, "k.none").unrestricted()).isFalse();
        assertThat(access.scopeOf(COORDINATOR, "nobody").covers(1L)).isFalse();

        // the совет is not programme-scoped (yet — see V36), and the demo account never is
        assertThat(access.scopeOf(COUNCIL, "sovet").unrestricted()).isTrue();
        assertThat(access.scopeOf(COORDINATOR, "admin").unrestricted()).isTrue();
    }

    @Test
    void which_roles_are_bound_is_data_not_code() {
        jdbc.update("UPDATE actor_role SET programme_scoped = TRUE WHERE code = 'SP_COUNCIL'");
        assertThat(access.scopeOf(COUNCIL, "sovet").covers(1L)).isFalse();

        jdbc.update("UPDATE actor_role SET programme_scoped = FALSE WHERE code = 'COORDINATOR'");
        assertThat(access.scopeOf(COORDINATOR, "k.none").unrestricted()).isTrue();
    }

    // ---- /council: the academic gate --------------------------------------------

    @Test
    void the_queue_shows_a_coordinator_only_their_own_programme() {
        assertThat(academicReview.awaitingAcademicReview(COORDINATOR, "k.inf"))
                .extracting(a -> a.getId()).containsExactly(INF_APP);
        assertThat(academicReview.awaitingAcademicReview(COORDINATOR, "k.kni"))
                .extracting(a -> a.getId()).containsExactly(KNI_APP);
        assertThat(academicReview.awaitingAcademicReview(COORDINATOR, "k.none")).isEmpty();
        assertThat(academicReview.awaitingAcademicReview(COUNCIL, "sovet"))
                .extracting(a -> a.getId()).containsExactly(INF_APP, KNI_APP);
    }

    @Test
    void a_case_on_another_programme_can_be_neither_read_nor_assessed_nor_decided() {
        assertThatThrownBy(() -> academicReview.caseFor(KNI_APP, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        // saving makes no transition, so only the service stands in the way of this one
        assertThatThrownBy(() -> academicReview.saveAssessment(KNI_APP, EnglishProofStatus.PROVEN,
                HumanDecision.APPROVED, HumanDecision.APPROVED, HumanDecision.PENDING, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> academicReview.decide(KNI_APP, EnglishProofStatus.PROVEN,
                HumanDecision.APPROVED, HumanDecision.APPROVED, HumanDecision.PENDING, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(status(KNI_APP)).isEqualTo("UNDER_ACADEMIC_REVIEW");
        assertThat(count("SELECT count(*) FROM application_condition_result WHERE application_id = 2")).isZero();
    }

    /** Since RC.1 (V39) the совет concludes the check; the координатор sees it, scoped. */
    @Test
    void a_coordinator_sees_a_decision_on_their_own_programme_among_the_decided() {
        assertThat(academicReview.caseFor(INF_APP, COORDINATOR, "k.inf").open()).isTrue();
        academicReview.decide(INF_APP, EnglishProofStatus.PROVEN, HumanDecision.APPROVED,
                HumanDecision.APPROVED, HumanDecision.PENDING, ActorRole.SP_COUNCIL, "sovet");

        assertThat(status(INF_APP)).isEqualTo("ELIGIBLE");
        assertThat(academicReview.decidedApplications(COORDINATOR, "k.inf"))
                .extracting(a -> a.getId()).containsExactly(INF_APP);
        assertThat(academicReview.decidedApplications(COORDINATOR, "k.kni")).isEmpty();
    }

    /** V36 {@code application_programme_scope_tg} — underneath the service. */
    @Test
    void the_database_refuses_a_status_change_by_a_coordinator_of_another_programme() {
        for (String outsider : new String[]{"k.inf", "k.none", "not-an-account"}) {
            assertThatThrownBy(() -> transitions.transition(KNI_APP, ApplicationStatus.WITHDRAWN, COORDINATOR, outsider))
                    .isInstanceOf(TransitionNotAllowedException.class)
                    .hasMessageContaining("is not assigned to the study programme");
        }
        assertThat(status(KNI_APP)).isEqualTo("UNDER_ACADEMIC_REVIEW");
        assertThat(count("SELECT count(*) FROM application_status_change WHERE application_id = 2")).isZero();

        // the same move by the programme's own координатор goes through, and is audited as theirs
        transitions.transition(KNI_APP, ApplicationStatus.WITHDRAWN, COORDINATOR, "k.kni");
        assertThat(jdbc.queryForObject(
                "SELECT actor_user FROM application_status_change WHERE application_id = 2", String.class))
                .isEqualTo("k.kni");
    }

    @Test
    void the_role_switching_demo_account_is_not_scoped() {
        // V10: one account that walks the whole procedure. It still names itself in the trail.
        transitions.transition(INF_APP, ApplicationStatus.WITHDRAWN, COORDINATOR, "admin");
        assertThat(status(INF_APP)).isEqualTo("WITHDRAWN");
    }

    // ---- /council: the прелиминарни листи ----------------------------------------

    @Test
    void the_lists_of_another_programme_are_out_of_reach() {
        assertThat(lists.programmesFor(1L, COORDINATOR, "k.inf")).extracting(c -> c.getId()).containsExactly(INF_CSP);
        assertThat(lists.programmesFor(1L, COORDINATOR, "k.none")).isEmpty();
        assertThat(lists.programmesFor(1L, COUNCIL, "sovet")).extracting(c -> c.getId())
                .containsExactlyInAnyOrder(INF_CSP, KNI_CSP);

        assertThatThrownBy(() -> lists.preliminary(KNI_CSP, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> lists.buildPreliminaryLists(KNI_CSP, Map.of(), COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        // publishing makes no transition either — the service is the only guard
        assertThatThrownBy(() -> lists.publish(KNI_CSP, "PRELIMINARY_ADMITTED", COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(count("SELECT count(*) FROM admission_list")).isZero();

        assertThat(lists.preliminary(INF_CSP, COORDINATOR, "k.inf").formed()).isFalse();
    }

    // ---- Art. 32(2): the договор ---------------------------------------------------

    @Test
    void a_coordinator_signs_as_head_only_for_their_own_programme() {
        assertThatThrownBy(() -> enrollment.sign(KNI_ACCEPTED, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> enrollment.sign(KNI_ACCEPTED, COORDINATOR, "k.none"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(headSignatures(KNI_ACCEPTED)).isZero();

        enrollment.sign(KNI_ACCEPTED, COORDINATOR, "k.kni");
        assertThat(jdbc.queryForObject("""
                SELECT s.signed_by FROM study_contract_signature s
                  JOIN study_contract c ON c.id = s.study_contract_id
                 WHERE c.application_id = 4 AND s.signatory_role = 'HEAD'
                """, String.class)).isEqualTo("k.kni");
    }

    /** V36 {@code scs_programme_scope_tg} — underneath the service. */
    @Test
    void the_database_refuses_the_signature_of_a_coordinator_of_another_programme() {
        Long kniContract = jdbc.queryForObject(
                "SELECT id FROM study_contract WHERE application_id = 4", Long.class);

        for (String outsider : new String[]{"k.inf", "k.none"}) {
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by)
                    VALUES (?, 'HEAD', ?)
                    """, kniContract, outsider))
                    .hasStackTraceContaining("is not assigned to the study programme of this договор");
        }
        assertThat(headSignatures(KNI_ACCEPTED)).isZero();

        // not keyed on HEAD: a programme-scoped account cannot sign under another label either
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO study_contract_signature (study_contract_id, signatory_role, signed_by)
                VALUES (?, 'DEAN', 'k.inf')
                """, kniContract))
                .hasStackTraceContaining("is not assigned to the study programme of this договор");
    }

    @Test
    void a_coordinator_cannot_take_back_another_programmes_head_signature() {
        enrollment.sign(KNI_ACCEPTED, COORDINATOR, "k.kni");

        // The row is found by signatory role, not by who signed — without the scope check
        // this deleted k.kni's signature.
        assertThatThrownBy(() -> enrollment.withdrawSignature(KNI_ACCEPTED, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(headSignatures(KNI_ACCEPTED)).isEqualTo(1);

        enrollment.withdrawSignature(KNI_ACCEPTED, COORDINATOR, "k.kni");
        assertThat(headSignatures(KNI_ACCEPTED)).isZero();
    }

    @Test
    void the_staff_contract_list_and_detail_follow_the_same_scope() {
        assertThat(enrollment.contractsAwaitingEnrollment(COORDINATOR, "k.inf"))
                .extracting(c -> c.getApplication().getId()).containsExactly(INF_ACCEPTED);
        assertThat(enrollment.contractsAwaitingEnrollment(COORDINATOR, "k.none")).isEmpty();
        // the служба signs as dean for every programme — it is not scoped
        assertThat(enrollment.contractsAwaitingEnrollment(ActorRole.ADMIN_OFFICE, "sluzba")).hasSize(2);

        assertThat(enrollment.contractForDisplay(INF_ACCEPTED, COORDINATOR, "k.inf")).isPresent();
        assertThatThrownBy(() -> enrollment.contractForDisplay(KNI_ACCEPTED, COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
        // the candidate's own contract is the candidate's — ownership is checked elsewhere
        assertThat(enrollment.contractForDisplay(KNI_ACCEPTED, ActorRole.CANDIDATE, "goran")).isPresent();
    }

    // ---- the assignments themselves ----------------------------------------------

    @Test
    void the_administrator_assigns_and_removes_programmes() {
        admin.assignProgramme(3L, 2L, "admin");
        admin.assignProgramme(3L, 2L, "admin");   // again: nothing changes, nothing fails

        assertThat(count("SELECT count(*) FROM app_user_study_program WHERE app_user_id = 3")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT assigned_by FROM app_user_study_program WHERE app_user_id = 3", String.class))
                .isEqualTo("admin");
        assertThat(academicReview.awaitingAcademicReview(COORDINATOR, "k.none"))
                .extracting(a -> a.getId()).containsExactly(KNI_APP);

        admin.unassignProgramme(3L, 2L);
        assertThat(academicReview.awaitingAcademicReview(COORDINATOR, "k.none")).isEmpty();
    }

    @Test
    void the_admin_screen_lists_every_coordinator_including_the_unassigned() {
        var accounts = admin.programmeAssignments();

        assertThat(accounts).extracting(a -> a.user().getUsername())
                .containsExactlyInAnyOrder("k.inf", "k.kni", "k.none");
        var none = accounts.stream().filter(a -> a.user().getUsername().equals("k.none")).findFirst().orElseThrow();
        assertThat(none.assignments()).isEmpty();
        var inf = accounts.stream().filter(a -> a.user().getUsername().equals("k.inf")).findFirst().orElseThrow();
        // read outside the transaction, as the template does (open-in-view is off)
        assertThat(inf.assignments()).extracting(a -> a.getStudyProgram().getName()).containsExactly("Информатика");
        assertThat(inf.has(1L)).isTrue();
        assertThat(inf.has(2L)).isFalse();
    }

    /** V36 {@code app_user_study_program_scoped_role_tg}. */
    @Test
    void only_a_programme_scoped_role_can_be_assigned_a_programme() {
        assertThatThrownBy(() -> admin.assignProgramme(4L, 1L, "admin"))
                .hasStackTraceContaining("only an account whose role is bound to a study programme");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by)
                VALUES (6, 1, 'test')
                """))
                .hasStackTraceContaining("only an account whose role is bound to a study programme");
    }

    /** V36 {@code app_user_role_keeps_assignments_tg} and {@code app_user_study_program_uq}. */
    @Test
    void a_role_cannot_be_changed_away_while_programmes_are_still_assigned() {
        assertThatThrownBy(() -> jdbc.update("UPDATE app_user SET role = 'SP_COUNCIL' WHERE id = 1"))
                .hasStackTraceContaining("still has study programmes assigned");

        jdbc.update("DELETE FROM app_user_study_program WHERE app_user_id = 1");
        jdbc.update("UPDATE app_user SET role = 'SP_COUNCIL' WHERE id = 1");

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by)
                VALUES (2, 2, 'test')
                """))
                .hasStackTraceContaining("app_user_study_program_uq");
    }

    /** V36 {@code app_user_study_program_user_fk} and {@code app_user_study_program_program_fk}. */
    @Test
    void an_assignment_points_at_a_real_account_and_a_real_programme_and_goes_with_them() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by)
                VALUES (2, 999, 'test')
                """))
                .hasStackTraceContaining("app_user_study_program_program_fk");
        // an account that does not exist has no role, so the role guard answers before the FK
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by)
                VALUES (999, 1, 'test')
                """))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);

        // ON DELETE CASCADE on the account: no assignment is left pointing at nobody
        jdbc.update("DELETE FROM app_user WHERE id = 2");
        assertThat(count("SELECT count(*) FROM app_user_study_program WHERE app_user_id = 2")).isZero();
        assertThat(count("""
                SELECT count(*) FROM pg_constraint
                 WHERE conname = 'app_user_study_program_user_fk' AND confdeltype = 'c'
                """)).isEqualTo(1);
    }

    private String status(Long id) {
        return jdbc.queryForObject("SELECT status FROM application WHERE id = ?", String.class, id);
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    private int headSignatures(Long applicationId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM study_contract_signature s
                  JOIN study_contract c ON c.id = s.study_contract_id
                 WHERE c.application_id = ? AND s.signatory_role = 'HEAD'
                """, Integer.class, applicationId);
    }
}
