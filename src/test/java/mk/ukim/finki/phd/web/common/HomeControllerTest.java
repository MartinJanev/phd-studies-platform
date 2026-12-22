package mk.ukim.finki.phd.web.common;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.common.Mentor;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.common.HomeRepository;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository;
import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository.Reminder;
import mk.ukim.finki.phd.service.enrollment.StudentRecordsService.Studies;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import mk.ukim.finki.phd.config.SecurityConfig;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(HomeController.class)
// Import the real rules: the slice would otherwise fall back to Boot's
// secure-everything default and 401 on pages we intend to be public.
@Import(SecurityConfig.class)
class HomeControllerTest {

    @Autowired
    MockMvc mvc;

    @MockBean mk.ukim.finki.phd.repository.common.HomeRepository home;

    // The global @ControllerAdvice needs it; a web-only slice has no repositories.
    @MockBean
    mk.ukim.finki.phd.service.common.CurrentUser currentUser;

    @MockBean mk.ukim.finki.phd.service.enrollment.StudentRecordsService records;

    @Test
    void a_student_sees_their_own_reminders_and_a_mentor_none() throws Exception {
        var student = new HomeRepository.Student(
                5, "Марко Николов", "INF", (short) 2, (short) 1, "ENROLLED_DOCTORAL");
        var marko = new AppUser();
        marko.setId(1L);
        marko.setUsername("student");
        marko.setCandidate(new Candidate());
        given(currentUser.user()).willReturn(Optional.of(marko));
        given(home.notices(1L)).willReturn(Map.of(student, List.of()));
        given(records.reminders("student")).willReturn(Map.of(5L, List.of(
                new Reminder(5, "FEE", (short) 2, null),
                new Reminder(5, "REENROL", null, "T-1 Етика"))));
        mvc.perform(get("/").param("lang", "en"))
                .andExpect(status().isOk())
                .andExpect(content()
                        .string(allOf(
                                containsString("Tuition for semester 2"),
                                containsString("T-1 Етика"),
                                not(containsString("No open submission periods.")))));

        var mentor = new AppUser();
        mentor.setId(2L);
        mentor.setUsername("mentor");
        mentor.setMentor(new Mentor());
        given(currentUser.user()).willReturn(Optional.of(mentor));
        given(home.notices(2L)).willReturn(Map.of(student, List.of()));
        mvc.perform(get("/").param("lang", "en"))
                .andExpect(content()
                        .string(not(containsString("Tuition for semester"))));
        then(records).should(never()).reminders("mentor");
    }

    @Test
    void only_a_student_sees_their_earned_credits_in_the_navigation() throws Exception {
        var file = new StudentRecordsRepository.Student(
                5, "Марко Николов", "M-1", "INF", (short) 2, "ENROLLED_DOCTORAL", new BigDecimal("180.00"));
        var passed = new StudentRecordsRepository.Activity(
                "CONFERENCE", "КОНФ-1", (short) 2, new BigDecimal("4.0"), 1L, "PASSED");
        given(currentUser.username()).willReturn(Optional.of("student"));
        given(records.myStudies("student")).willReturn(List.of(new Studies(file, List.of(), List.of(passed))));

        given(currentUser.role()).willReturn(Optional.of(ActorRole.CANDIDATE));
        mvc.perform(get("/").param("lang", "en"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("4 of 180 ECTS earned")));

        given(currentUser.role()).willReturn(Optional.of(ActorRole.MENTOR));
        mvc.perform(get("/").param("lang", "en"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("ECTS earned"))));
    }

    @Test
    void home_page_renders() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("home"));
    }
}
