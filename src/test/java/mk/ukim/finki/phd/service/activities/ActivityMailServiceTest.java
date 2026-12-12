package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.service.activities.ActivityMailService.Delivery;
import mk.ukim.finki.phd.service.activities.ActivityMailService.MentorWithoutAccount;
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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A42.8f. Programme INF (1) is k.inf's, KNI (2) is k.kni's.
 *
 * <pre>
 *   mentor 1 Active       account                students: Ana (INF)
 *   mentor 2 Missing      no account             students: Bojan (INF), Vera (KNI)
 *   mentor 3 Deactivated  account switched off   students: Goran (INF, on hold)
 *   mentor 4 Former       no account             students: Dana (INF, ended)
 *   mentor 5 Idle         no account             no students
 * </pre>
 */
@SpringBootTest
@Testcontainers
class ActivityMailServiceTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    private static final ActorRole COORDINATOR = ActorRole.COORDINATOR;
    private static final long INF = 1, KNI = 2;

    @Autowired ActivityMailService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE notification_outbox, in_app_notice, doctoral_student_status_change, doctoral_student, application,
                     app_user, mentor, candidate, call_study_program, call, professor, study_program
                     RESTART IDENTITY CASCADE
            """);
        // Enrolled students are placed with triggers off: admission is not under test.
        new TransactionTemplate(txManager).executeWithoutResult(tx -> {
            jdbc.execute("SET LOCAL session_replication_role = replica");
            jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects)
            VALUES (1,'INF','Informatika','Informatics',3,180), (2,'KNI','KNI','CSE',3,180);
            INSERT INTO call (id, academic_year, name, name_en, status, published_on, teaching_starts_on,
                              submission_deadline, preliminary_list_date, appeal_deadline,
                              final_list_date, enrollment_deadline, organizer_unit, selection_criteria)
            VALUES (1,'2024/2025','Call','Call','PUBLISHED',DATE '2024-03-01',DATE '2024-10-01',
                    TIMESTAMPTZ '2024-04-30 21:59Z',TIMESTAMPTZ '2024-05-15 10:00Z',
                    TIMESTAMPTZ '2024-05-25 21:59Z',TIMESTAMPTZ '2024-06-10 10:00Z',
                    TIMESTAMPTZ '2024-09-15 21:59Z','FINKI','Criteria');
            INSERT INTO call_study_program (id, call_id, study_program_id, available_slots, tuition_amount,
                                            ects_min, ects_min_integrated, gpa_min, english_level_min)
            VALUES (1,1,1,10,60000,300,360,8.00,'B2'), (2,1,2,10,60000,300,360,8.00,'B2');
            INSERT INTO professor (id, first_name, last_name, email)
            VALUES (1,'A','Active','active@example.mk'), (2,'M','Missing','missing@example.mk'),
                   (3,'D','Deactivated','deactivated@example.mk'), (4,'F','Former','former@example.mk'),
                   (5,'I','Idle','idle@example.mk');
            INSERT INTO mentor (id, professor_id) VALUES (1,1), (2,2), (3,3), (4,4), (5,5);
            INSERT INTO candidate (id, first_name, last_name, email, date_of_birth, citizenship,
                                   identity_document_type, identity_document_number)
            VALUES (1,'Ana','A','ana@example.mk',DATE '1998-04-12','MK','NATIONAL_ID','120'),
                   (2,'Bojan','B','bojan@example.mk',DATE '1997-01-01','MK','NATIONAL_ID','130'),
                   (3,'Vera','V','vera@example.mk',DATE '1996-01-01','MK','NATIONAL_ID','140'),
                   (4,'Goran','G','goran@example.mk',DATE '1995-01-01','MK','NATIONAL_ID','150'),
                   (5,'Dana','D','dana@example.mk',DATE '1995-01-01','MK','NATIONAL_ID','160');
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, mentor_id, active)
            VALUES (1,'k.inf','x','K INF','k.inf@example.mk','COORDINATOR',NULL,TRUE),
                   (2,'k.kni','x','K KNI','k.kni@example.mk','COORDINATOR',NULL,TRUE),
                   (3,'m.active','x','A Active','active@example.mk','MENTOR',1,TRUE),
                   (4,'m.off','x','D Deactivated','deactivated@example.mk','MENTOR',3,FALSE);
            INSERT INTO app_user_study_program (app_user_id, study_program_id, assigned_by)
            VALUES (1,1,'test'), (2,2,'test');
            INSERT INTO application (id,candidate_id,call_study_program_id,application_code,status,submitted_at,proposed_mentor_id)
            VALUES (1,1,1,'INF-0001','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',1),
                   (2,2,1,'INF-0002','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',2),
                   (3,3,2,'KNI-0003','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',2),
                   (4,4,1,'INF-0004','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',3),
                   (5,5,1,'INF-0005','ENROLLED',TIMESTAMPTZ '2024-04-20 10:00Z',4);
            INSERT INTO doctoral_student (id, application_id, matriculation_number, academic_status, ended_reason)
            VALUES (1,1,'M-1','ENROLLED_DOCTORAL',NULL), (2,2,'M-2','ENROLLED_DOCTORAL',NULL),
                   (3,3,'M-3','ENROLLED_DOCTORAL',NULL), (4,4,'M-4','ON_HOLD',NULL),
                   (5,5,'M-5','ENDED','BY_LAW');
            """);
        });
    }

    // ---- Mentors without an account (E3) --------------------------------------------

    @Test
    void names_mentors_of_current_students_with_no_account_or_a_deactivated_one() {
        assertThat(service.mentorsWithoutAccount(COORDINATOR, "k.inf")).containsExactly(
                new MentorWithoutAccount("D Deactivated", "deactivated@example.mk", true, List.of("Goran G (INF)")),
                new MentorWithoutAccount("M Missing", "missing@example.mk", false, List.of("Bojan B (INF)")));
    }

    @Test
    void a_coordinator_sees_only_the_students_of_their_own_programme() {
        assertThat(service.mentorsWithoutAccount(COORDINATOR, "k.kni")).containsExactly(
                new MentorWithoutAccount("M Missing", "missing@example.mk", false, List.of("Vera V (KNI)")));
        assertThat(service.mentorsWithoutAccount(COORDINATOR, "nobody")).isEmpty();
        assertThat(service.mentorsWithoutAccount(ActorRole.SYSTEM_ADMIN, "admin"))
                .extracting(MentorWithoutAccount::students)
                .containsExactly(List.of("Goran G (INF)"), List.of("Bojan B (INF)", "Vera V (KNI)"));
    }

    // ---- Deliveries -----------------------------------------------------------------

    private void mails() {
        jdbc.execute("""
            INSERT INTO notification_outbox (recipient_user_id, recipient_email, template, status, attempts, last_error,
                                             sent_at, source_type, source_id)
            VALUES (1,'k.inf@example.mk','event-open','SENT',1,NULL,now(),'activity_event',7),
                   (3,NULL,'event-open','PENDING',0,NULL,NULL,'activity_event',7),
                   (4,'deactivated@example.mk','event-open','FAILED',10,'550 no such user',NULL,'activity_event',7),
                   (2,NULL,'event-open','NO_ADDRESS',0,NULL,NULL,'activity_event',7),
                   (1,NULL,'event-open','PENDING',0,NULL,NULL,'activity_event',8),
                   (1,NULL,'submission-returned','PENDING',0,NULL,NULL,'activity_submission',7)
            """);
    }

    @Test
    void lists_one_event_s_mails_with_the_problems_first() {
        mails();
        List<Delivery> d = service.deliveries(INF, "activity_event", List.of(7L), COORDINATOR, "k.inf");

        assertThat(d).extracting(Delivery::status).containsExactly("FAILED", "NO_ADDRESS", "PENDING", "SENT");
        assertThat(d).extracting(Delivery::recipient).containsExactly("D Deactivated", "K KNI", "A Active", "K INF");
        assertThat(d.get(0).address()).isEqualTo("deactivated@example.mk");
        assertThat(d.get(0).attempts()).isEqualTo(10);
        assertThat(d.get(0).nextAttemptAt()).as("given up").isNull();
        assertThat(d.get(2).nextAttemptAt()).isNotNull();
        assertThat(d.get(3).sentAt()).isNotNull();
    }

    @Test
    void lists_several_sources_and_nothing_for_none() {
        mails();
        assertThat(service.deliveries(INF, "activity_event", List.of(7L, 8L), COORDINATOR, "k.inf")).hasSize(5);
        assertThat(service.deliveries(INF, "activity_submission", List.of(7L), COORDINATOR, "k.inf")).hasSize(1);
        assertThat(service.deliveries(INF, "activity_submission", List.of(), COORDINATOR, "k.inf")).isEmpty();
    }

    @Test
    void refuses_another_programme_s_coordinator() {
        mails();
        assertThatThrownBy(() -> service.deliveries(KNI, "activity_event", List.of(7L), COORDINATOR, "k.inf"))
                .isInstanceOf(AccessDeniedException.class);
    }
}
