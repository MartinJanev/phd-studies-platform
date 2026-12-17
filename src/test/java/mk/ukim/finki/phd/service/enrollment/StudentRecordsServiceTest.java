package mk.ukim.finki.phd.service.enrollment;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository.NewPayment;
import mk.ukim.finki.phd.web.common.ErrorKeys;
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

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The student file through the real guards: payments (PSF-74, V81). Марко and Ива are enrolled in
 * INF; sluzba is the служба, koordinator a coordinator who keeps no records.
 */
@SpringBootTest
@Testcontainers
class StudentRecordsServiceTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired StudentRecordsService records;
    @Autowired ErrorKeys errorKeys;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    static final ActorRole OFFICE = ActorRole.valueOf("ADMIN_OFFICE");
    static final ActorRole COORDINATOR = ActorRole.valueOf("COORDINATOR");

    @BeforeEach
    void seed() {
        jdbc.execute("""
            TRUNCATE student_payment, doctoral_student, application_status_change, application, app_user,
                     candidate, call_study_program, call, study_program, mentor, professor RESTART IDENTITY CASCADE
            """);
        jdbc.execute("""
            INSERT INTO study_program (id, code, name, name_en, duration_years, total_ects) VALUES
                (1, 'INF', 'Информатика', 'Informatics', 3, 180);
            INSERT INTO professor (id, first_name, last_name, email, title) VALUES (1, 'Ана', 'А', 'a@finki.mk', 'проф. д-р');
            INSERT INTO mentor (id, professor_id) VALUES (1, 1);
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, active) VALUES
                (10, 'koordinator', 'x', 'Координатор', 'k@e.mk', 'COORDINATOR', TRUE),
                (11, 'sluzba', 'x', 'Служба', 's@e.mk', 'ADMIN_OFFICE', TRUE);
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
                   (2, 'Ива', 'Ивановска', 'i@e.mk', DATE '1996-02-03', 'MK', 'NATIONAL_ID', '2');
            INSERT INTO application (id, candidate_id, call_study_program_id, application_code, status, submitted_at,
                                     proposed_mentor_id)
            VALUES (1, 1, 1, 'INF-1', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00Z', 1),
                   (2, 2, 1, 'INF-2', 'ENROLLED', TIMESTAMPTZ '2097-04-20 10:00Z', 1);
            INSERT INTO doctoral_student (id, application_id, matriculation_number, current_semester)
            VALUES (1, 1, 'M-1', 1), (2, 2, 'M-2', 1);
            """);
        });
        jdbc.execute("""
            INSERT INTO app_user (id, username, password_hash, full_name, email, role, candidate_id, active) VALUES
                (1, 'marko', 'x', 'Марко', 'm@e.mk', 'CANDIDATE', 1, TRUE),
                (2, 'iva', 'x', 'Ива', 'i@e.mk', 'CANDIDATE', 2, TRUE);
            """);
    }

    static NewPayment fee(int semester, String reference, LocalDate paidOn) {
        return new NewPayment("SEMESTER_FEE", (short) semester, "  ", new BigDecimal("30000"), " mkd ", paidOn, " " + reference);
    }

    @Test
    void the_office_records_a_payment_and_only_its_student_sees_it() {
        records.recordPayment(1, fee(1, "UP-1", LocalDate.of(2026, 10, 1)), OFFICE, "sluzba");
        records.recordPayment(1, new NewPayment("OTHER", null, "Пријава на тема", new BigDecimal("1500"), "EUR",
                LocalDate.of(2026, 11, 2), "UP-2"), OFFICE, "sluzba");

        assertThat(records.myPayments("marko")).extracting(p -> p.reference())
                .as("most recent first").containsExactly("UP-2", "UP-1");
        var first = records.myPayments("marko").get(1);
        assertThat(first.currency()).isEqualTo("MKD");
        assertThat(first.description()).isNull();
        assertThat(first.recordedBy()).isEqualTo("sluzba");
        assertThat(records.myPayments("iva")).as("another student's history").isEmpty();
        assertThat(records.myPayments("sluzba")).isEmpty();
    }

    @Test
    void a_role_that_keeps_no_payments_is_refused_with_its_own_message() {
        assertThat(records.keptBy(OFFICE)).contains("PAYMENT");
        assertThat(records.keptBy(COORDINATOR)).isEmpty();
        assertThatThrownBy(() -> records.recordPayment(1, fee(1, "UP-1", LocalDate.of(2026, 10, 1)), COORDINATOR, "koordinator"))
                .satisfies(e -> assertThat(errorKeys.of(e, "fallback")).isEqualTo("constraint.student_payment_recorder"));
        assertThatThrownBy(() -> records.recordPayment(1, fee(1, "UP-1", LocalDate.now().plusDays(1)), OFFICE, "sluzba"))
                .satisfies(e -> assertThat(errorKeys.of(e, "fallback")).isEqualTo("constraint.student_payment_paid_on"));
        assertThat(records.myPayments("marko")).isEmpty();
    }

    @Test
    void an_unknown_student_is_not_found() {
        assertThatThrownBy(() -> records.recordPayment(99, fee(1, "UP-1", LocalDate.of(2026, 10, 1)), OFFICE, "sluzba"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
