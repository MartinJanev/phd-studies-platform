package mk.ukim.finki.phd.web.common;

import mk.ukim.finki.phd.service.common.RegistrationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;

/** Candidate self-registration (spec: "Регистрација / најава"). */
@Controller
public class RegistrationController {

    private static final Logger log = LoggerFactory.getLogger(RegistrationController.class);

    private final RegistrationService registration;

    public RegistrationController(RegistrationService registration) {
        this.registration = registration;
    }

    @GetMapping("/register")
    public String form() {
        return "register";
    }

    @PostMapping("/register")
    public String register(@RequestParam String username,
                           @RequestParam String password,
                           @RequestParam String firstName,
                           @RequestParam String lastName,
                           @RequestParam String email,
                           @RequestParam(required = false) String phone,
                           @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate dateOfBirth,
                           @RequestParam String citizenship,
                           @RequestParam String identityDocumentType,
                           @RequestParam String identityDocumentNumber,
                           RedirectAttributes redirect) {
        try {
            registration.register(username, password, firstName, lastName, email, phone,
                    dateOfBirth, citizenship, identityDocumentType, identityDocumentNumber);
            redirect.addFlashAttribute("registered", true);
            return "redirect:/login";
        } catch (RegistrationService.RegistrationRefusedException e) {
            redirect.addFlashAttribute("errorKey", e.getMessageKey());
            return "redirect:/register";
        } catch (RuntimeException e) {
            // Anything the database refused that we did not anticipate — a duplicate
            // identity document, or a citizenship code that is not two upper-case letters.
            // The raw constraint message is logged, never shown: it is untranslated, it is
            // meaningless to a candidate, and it leaks schema and constraint names.
            log.warn("registration failed for username '{}'", username, e);
            redirect.addFlashAttribute("errorKey", "register.error.unknown");
            return "redirect:/register";
        }
    }
}
