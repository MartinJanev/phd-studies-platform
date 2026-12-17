package mk.ukim.finki.phd.web.activities;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.activities.PreparationRepository.Recipient;
import mk.ukim.finki.phd.service.activities.PreparationService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PreparationController.class)
@Import({SecurityConfig.class, ErrorKeys.class})
class PreparationControllerTest {
    @Autowired MockMvc mvc;
    @MockBean PreparationService service;
    @MockBean CurrentUser currentUser;

    @Test
    @WithMockUser(username = "student", roles = "CANDIDATE")
    void student_sees_the_recipient_and_must_explicitly_share() throws Exception {
        given(currentUser.role()).willReturn(Optional.of(ActorRole.CANDIDATE));
        given(currentUser.requireUsername()).willReturn("student");
        given(service.recipients("student")).willReturn(List.of(new Recipient(3, 7, "Mentor Name", "KNI")));
        mvc.perform(get("/my/preparation").param("lang", "en")).andExpect(status().isOk())
                .andExpect(content().string(containsString("KNI · Mentor Name")))
                .andExpect(content().string(containsString("Share with mentor")));
        var file = new MockMultipartFile("file", "paper.pdf", "application/pdf", new byte[]{1});
        mvc.perform(multipart("/my/preparation").file(file).param("studentId", "3").param("mentorId", "7"))
                .andExpect(status().isForbidden());
        mvc.perform(multipart("/my/preparation").file(file).param("studentId", "3").param("mentorId", "7")
                        .with(csrf())).andExpect(status().is3xxRedirection());
        then(service).should().share("student", 3, 7, file);
        mvc.perform(get("/mentor/preparation")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "MENTOR")
    void mentor_cannot_post_as_a_student() throws Exception {
        mvc.perform(multipart("/my/preparation").with(csrf())).andExpect(status().isForbidden());
        then(service).shouldHaveNoInteractions();
    }
}
