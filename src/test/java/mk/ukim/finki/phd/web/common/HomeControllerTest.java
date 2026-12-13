package mk.ukim.finki.phd.web.common;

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

    @Test
    void home_page_renders() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("home"));
    }
}
