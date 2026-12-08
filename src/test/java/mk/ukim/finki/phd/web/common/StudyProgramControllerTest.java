package mk.ukim.finki.phd.web.common;

import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.repository.common.StudyProgramRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import mk.ukim.finki.phd.config.SecurityConfig;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.domain.Sort;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(StudyProgramController.class)
// Import the real rules: the slice would otherwise fall back to Boot's
// secure-everything default and 401 on pages we intend to be public.
@Import(SecurityConfig.class)
class StudyProgramControllerTest {

    @Autowired
    MockMvc mvc;

    // The global @ControllerAdvice needs it; a web-only slice has no repositories.
    @MockBean
    mk.ukim.finki.phd.service.common.CurrentUser currentUser;

    @MockBean
    StudyProgramRepository studyPrograms;

    @Test
    void lists_study_programmes() throws Exception {
        StudyProgram inf = new StudyProgram();
        inf.setCode("INF");
        inf.setName("Информатика");
        inf.setNameEn("Informatics");
        inf.setDurationYears((short) 3);
        inf.setTotalEcts(new BigDecimal("180"));
        inf.setActive(true);
        given(studyPrograms.findAll(any(Sort.class))).willReturn(List.of(inf));

        mvc.perform(get("/study-programs"))
                .andExpect(status().isOk())
                .andExpect(view().name("study-program/list"))
                .andExpect(model().attributeExists("studyPrograms"))
                .andExpect(content().string(containsString("INF")))
                .andExpect(content().string(containsString("Информатика")));
    }
}
