package mk.ukim.finki.phd.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Form-login security.
 *
 * <p>The URL rules below are a COARSE OUTER GATE only. They cannot express "this role may
 * make this transition from this state" — that is enforced in the domain and, ultimately,
 * by the database guard (V2). This is deliberate: URL-level roles are not
 * sufficient for our per-transition authorization requirement, so never treat a passing
 * URL rule as proof that an action is allowed.
 *
 * <p>Local authentication against {@code app_user}. FINKI's CAS can replace the
 * authentication mechanism later without touching the screens or the role vocabulary.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/", "/login", "/register", "/error", "/css/**", "/js/**", "/images/**").permitAll()
                .requestMatchers("/study-programs", "/conferences").permitAll()
                // Art. 20(1): the Конкурс is published publicly. Reading it needs no account;
                // applying does. Must precede /calls/** — that one is the coordinator's.
                .requestMatchers("/open-calls").permitAll()
                // Candidate portal
                .requestMatchers("/my/**").hasRole("CANDIDATE")
                // Staff areas — coarse; the real check happens per transition
                .requestMatchers("/review/**").hasAnyRole("ADMIN_OFFICE", "COORDINATOR", "SP_COUNCIL")
                // Art. 47(1) (TX.21): the mentor's yearly report goes to the совет, not the
                // координатор — so this one /council screen is the совет's alone. Before the
                // wider rule below, because the first matching rule wins.
                .requestMatchers("/council/mentor-reports/**").hasRole("SP_COUNCIL")
                // Art. 37(4) (RC.13b): the молба for changing subjects is decided by the совет.
                .requestMatchers("/council/subject-changes/**").hasRole("SP_COUNCIL")
                // Elaborate p.18, rule 4 (T6.8): so is the review of subjects from another programme.
                .requestMatchers("/council/cross-programme/**").hasRole("SP_COUNCIL")
                // Art. 11, 23(1), 27(2): concluding the academic check and forming the листи
                // are acts of the совет (RC.1, V39). The координатор keeps the queue and
                // "save" — preparing an assessment — below. Must precede /council/**.
                .requestMatchers("/council/programmes", "/council/programmes/**",
                                 "/council/applications/*/decide").hasRole("SP_COUNCIL")
                .requestMatchers("/council/**").hasAnyRole("COORDINATOR", "SP_COUNCIL")
                // Приговори: Art. 28(2)-(3) addresses them to the совет; V2 grants T13/T14 to
                // SP_COUNCIL alone since V39 removed V12's copies.
                .requestMatchers("/appeals/**").hasRole("SP_COUNCIL")
                // Управување со конкурс. The spec is ambiguous about the owner: the use-case
                // list gives it to the COORDINATOR, workflow Фаза 1 to the СОВЕТ. Both are
                // allowed until the professor settles it.
                .requestMatchers("/calls/**").hasAnyRole("COORDINATOR", "SP_COUNCIL")
                .requestMatchers("/mentor/**").hasRole("MENTOR")
                // The student's yearly report (RC.7, V74): the совет decides, the координатор follows
                // them. Which of the two decides is rows in annual_report_allowed_transition.
                .requestMatchers("/reports/**").hasAnyRole("COORDINATOR", "SP_COUNCIL", "SYSTEM_ADMIN")
                // Статус на студент (RC.15). Art. 77(3) and 76(3) give the decisions to the
                // совет; the coordinator is let in on the same footing as for /calls.
                .requestMatchers("/students/**").hasAnyRole("COORDINATOR", "SP_COUNCIL", "SYSTEM_ADMIN")
                // The student file's records the служба keeps (Art. 89): confirmed payments (PSF-74).
                // Who may record them is student_record_keeper (V81); the administrator may look.
                .requestMatchers("/records/**").hasAnyRole("ADMIN_OFFICE", "SYSTEM_ADMIN")
                // Mentors no notification reaches (A42.8f): the administrator opens the accounts, so this
                // one page is theirs too. Must precede the wider /activities/** below.
                .requestMatchers("/activities/mentors-without-account").hasAnyRole("COORDINATOR", "SYSTEM_ADMIN")
                // Art. 32: the candidate generates/confirms their contract; the coordinator
                // (раководител) and the dean provide the other two signatures, and the служба
                // follows the contracts. The service maps each acting role to at most one
                // signatory role (V42: only DEAN signs as the dean).
                .requestMatchers("/enrollment/**")
                    .hasAnyRole("CANDIDATE", "COORDINATOR", "DEAN", "ADMIN_OFFICE", "SYSTEM_ADMIN")
                // Art. 42(4): the совет organises the conferences; diagram A.1 gives the steps to the
                // раководител (the координатор, open question #4). Both, scoped to their programmes (V59).
                .requestMatchers("/activities/**").hasAnyRole("COORDINATOR", "SP_COUNCIL")
                // A42.5b/c: the conference session and its записник. The school's representative
                // (DOCTORAL_BOARD) sits on every conference commission (Art. 42(4)), so it is let in
                // here only; the service admits an organiser of the programme or a member of the
                // candidate's approved commission. Must precede /commissions/**.
                .requestMatchers("/commissions/sessions", "/commissions/sessions/**", "/commissions/minutes/**")
                    .hasAnyRole("MENTOR", "COORDINATOR", "SP_COUNCIL", "DOCTORAL_BOARD")
                // A42.3e: the commission's composers and approvers. Which of them may do what is
                // commission_allowed_transition (V77, open question #9); the service reads it.
                .requestMatchers("/commissions/**").hasAnyRole("MENTOR", "COORDINATOR", "SP_COUNCIL")
                .requestMatchers("/board/**").hasAnyRole("DOCTORAL_BOARD", "SYSTEM_ADMIN")
                // Administration/demo tooling
                .requestMatchers("/admin/**", "/switch-role").hasRole("SYSTEM_ADMIN")
                .anyRequest().authenticated())
            .formLogin(form -> form
                .loginPage("/login")
                .defaultSuccessUrl("/", true)
                .permitAll())
            .logout(logout -> logout
                .logoutSuccessUrl("/")
                .permitAll());
        return http.build();
    }
}
