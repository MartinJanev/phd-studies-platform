package mk.ukim.finki.phd.config;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.CandidateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class SecurityConfigTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired MockMvc mvc;
    @Autowired AppUserRepository users;
    @Autowired CandidateRepository candidates;
    @Autowired PasswordEncoder encoder;

    @BeforeEach
    void seedUsers() {
        users.deleteAll();
        candidates.deleteAll();

        Candidate c = new Candidate();
        c.setFirstName("Ана"); c.setLastName("Стојанова");
        c.setEmail("ana@example.mk"); c.setDateOfBirth(LocalDate.parse("1998-04-12"));
        c.setCitizenship("MK"); c.setIdentityDocumentType("NATIONAL_ID");
        c.setIdentityDocumentNumber("1204998455012");
        c = candidates.save(c);

        AppUser candidateUser = new AppUser();
        candidateUser.setUsername("ana");
        candidateUser.setPasswordHash(encoder.encode("tajna"));
        candidateUser.setFullName("Ана Стојанова");
        candidateUser.setEmail("ana@example.mk");
        candidateUser.setRole("CANDIDATE");
        candidateUser.setCandidate(c);
        candidateUser.setActive(true);
        users.save(candidateUser);

        AppUser council = new AppUser();
        council.setUsername("sovet.k");
        council.setPasswordHash(encoder.encode("tajna"));
        council.setFullName("Совет");
        council.setEmail("sovet@finki.ukim.mk");
        council.setRole("SP_COUNCIL");
        council.setActive(true);
        users.save(council);
    }

    @Test
    void public_pages_need_no_login() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk());
        mvc.perform(get("/study-programs")).andExpect(status().isOk());
        mvc.perform(get("/login")).andExpect(status().isOk());
    }

    /** The error page itself must render for anyone — otherwise an anonymous visitor's error becomes a login redirect. */
    @Test
    void the_error_page_needs_no_login() throws Exception {
        mvc.perform(get("/error"))
                .andExpect(result -> assertThat(result.getResponse().getRedirectedUrl()).isNull());
    }

    @Test
    void a_protected_page_redirects_an_anonymous_visitor_to_login() throws Exception {
        mvc.perform(get("/my/applications"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void login_succeeds_with_the_right_password() throws Exception {
        mvc.perform(formLogin("/login").user("ana").password("tajna"))
                .andExpect(authenticated().withUsername("ana").withRoles("CANDIDATE"));
    }

    @Test
    void login_fails_with_a_wrong_password() throws Exception {
        mvc.perform(formLogin("/login").user("ana").password("nope"))
                .andExpect(unauthenticated());
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void a_candidate_may_not_open_the_board_area() throws Exception {
        mvc.perform(get("/board/programmes")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = "SYSTEM_ADMIN")
    void a_system_admin_may_open_the_board_area() throws Exception {
        mvc.perform(get("/board/programmes")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    void a_candidate_may_not_open_the_appeals_area() throws Exception {
        // Art. 28(2) addresses приговори to the совет; the candidate files, and sees only
        // their own приговор under /my/**.
        mvc.perform(get("/appeals")).andExpect(status().isForbidden());
    }

    @Test
    void the_password_is_stored_hashed_not_in_plaintext() throws Exception {
        AppUser stored = users.findByUsernameIgnoreCase("ana").orElseThrow();
        assertThat(stored.getPasswordHash()).isNotEqualTo("tajna").startsWith("$2");
        assertThat(encoder.matches("tajna", stored.getPasswordHash())).isTrue();
    }

    @Test
    void a_candidate_user_must_be_linked_to_a_candidate_record() {
        AppUser broken = new AppUser();
        broken.setUsername("ghost");
        broken.setPasswordHash(encoder.encode("x"));
        broken.setFullName("Ghost");
        broken.setEmail("g@example.mk");
        broken.setRole("CANDIDATE");   // CANDIDATE role but no candidate link
        broken.setActive(true);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> users.saveAndFlush(broken))
                .isInstanceOf(Exception.class);   // DB check constraint fires
    }
}
