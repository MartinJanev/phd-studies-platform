package mk.ukim.finki.phd.web.enrollment.records;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository.Attempt;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository.Course;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository.NewPayment;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository.Payment;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository.Student;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.enrollment.StudentRecordsService;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import mk.ukim.finki.phd.web.enrollment.candidate.MyStudiesController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({StudentRecordsController.class, MyStudiesController.class})
@Import({SecurityConfig.class, ErrorKeys.class})
class StudentRecordsControllerTest {
    @Autowired MockMvc mvc;
    @MockBean StudentRecordsService records;
    @MockBean CurrentUser currentUser;

    static final ActorRole OFFICE = ActorRole.valueOf("ADMIN_OFFICE");
    static final Payment FEE = new Payment(5, "SEMESTER_FEE", (short) 1, null, new BigDecimal("30000.00"), "MKD",
            LocalDate.of(2026, 10, 1), "UP-1", "sluzba", Instant.now());

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void the_office_records_a_confirmed_payment() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(OFFICE));
        given(currentUser.requireUsername()).willReturn("sluzba");
        given(records.student(3)).willReturn(new Student(3, "Марко Николов", "M-1", "INF", (short) 1, "ENROLLED_DOCTORAL"));
        given(records.keptBy(OFFICE)).willReturn(Set.of("PAYMENT"));
        given(records.payments(3)).willReturn(List.of(FEE));

        mvc.perform(get("/records/3").param("lang", "en")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Tuition for semester 1")))
                .andExpect(content().string(containsString("Record a confirmed payment")));
        mvc.perform(post("/records/3/payments").param("purpose", "SEMESTER_FEE").param("semester", "1")
                        .param("amount", "30000").param("currency", "MKD").param("paidOn", "2026-10-01")
                        .param("reference", "UP-1"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/records/3/payments").with(csrf()).param("purpose", "SEMESTER_FEE").param("semester", "1")
                        .param("amount", "30000").param("currency", "MKD").param("paidOn", "2026-10-01")
                        .param("reference", "UP-1"))
                .andExpect(redirectedUrl("/records/3"));
        then(records).should().recordPayment(eq(3L), eq(new NewPayment("SEMESTER_FEE", (short) 1, null,
                new BigDecimal("30000"), "MKD", LocalDate.of(2026, 10, 1), "UP-1")), eq(OFFICE), eq("sluzba"));
    }

    @Test
    @WithMockUser(username = "sluzba", roles = "ADMIN_OFFICE")
    void the_office_records_a_grade_and_enrols_a_failed_course_again() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(OFFICE));
        given(currentUser.requireUsername()).willReturn("sluzba");
        given(records.student(3)).willReturn(new Student(3, "Марко Николов", "M-1", "INF", (short) 2, "ENROLLED_DOCTORAL"));
        given(records.keptBy(OFFICE)).willReturn(Set.of("PAYMENT", "COURSE_RESULT"));
        given(records.courses(3)).willReturn(List.of(new Course(11, "T-1", "Етика", new BigDecimal("3.00"), (short) 1,
                List.of(new Attempt(1, 1, (short) 1, "NOT_COMPLETED", null, null, "ЗАП-1", "sluzba", Instant.now())))));

        mvc.perform(get("/records/3").param("lang", "en")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Attempt 1 · semester 1:")))
                .andExpect(content().string(containsString("Enrol again in semester 2")));
        mvc.perform(post("/records/3/courses/11/result").with(csrf()).param("outcome", "PASSED")
                        .param("grade", "9").param("recordRef", "ЗАП-2"))
                .andExpect(redirectedUrl("/records/3#courses"));
        then(records).should().recordResult(3L, 11L, "PASSED", (short) 9, "ЗАП-2", OFFICE, "sluzba");
        mvc.perform(post("/records/3/courses/11/reenrol").with(csrf())).andExpect(redirectedUrl("/records/3#courses"));
        then(records).should().reenrol(3L, 11L, OFFICE, "sluzba");
    }

    @Test
    @WithMockUser(username = "koordinator", roles = "SYSTEM_ADMIN")
    void a_role_that_keeps_no_payments_sees_no_form() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.SYSTEM_ADMIN));
        given(records.student(3)).willReturn(new Student(3, "Марко Николов", "M-1", "INF", (short) 1, "ENROLLED_DOCTORAL"));
        given(records.keptBy(any())).willReturn(Set.of());
        given(records.payments(3)).willReturn(List.of());
        mvc.perform(get("/records/3").param("lang", "en")).andExpect(status().isOk())
                .andExpect(content().string(containsString("No payments recorded.")))
                .andExpect(content().string(not(containsString("Record a confirmed payment"))));
    }

    @Test
    @WithMockUser(username = "student", roles = "CANDIDATE")
    void a_student_reads_their_own_payments_and_cannot_open_the_records() throws Exception {
        given(currentUser.requireUsername()).willReturn("student");
        given(records.myPayments("student")).willReturn(List.of(FEE));
        mvc.perform(get("/my/payments").param("lang", "en")).andExpect(status().isOk())
                .andExpect(content().string(containsString("UP-1")));
        mvc.perform(get("/records")).andExpect(status().isForbidden());
        mvc.perform(get("/records/3")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "student", roles = "CANDIDATE")
    void a_student_with_no_payments_sees_the_empty_state() throws Exception {
        given(currentUser.requireUsername()).willReturn("student");
        given(records.myPayments("student")).willReturn(List.of());
        mvc.perform(get("/my/payments").param("lang", "en")).andExpect(status().isOk())
                .andExpect(content().string(containsString("No payments recorded.")));
    }
}
