package mk.ukim.finki.phd.web;

import mk.ukim.finki.phd.service.RegistrationService;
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
                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateOfBirth,
                           @RequestParam String citizenship,
                           @RequestParam String identityDocumentType,
                           @RequestParam String identityDocumentNumber,
                           RedirectAttributes redirect) {
        try {
            registration.register(username, password, firstName, lastName, email, phone,
                    dateOfBirth, citizenship, identityDocumentType, identityDocumentNumber);
            redirect.addFlashAttribute("registered", true);
            return "redirect:/login";
        } catch (RegistrationService.UsernameTakenException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/register";
        } catch (RuntimeException e) {
            // e.g. a duplicate identity document, or a citizenship code that is not two
            // upper-case letters — both refused by the database.
            Throwable root = e;
            while (root.getCause() != null && root.getCause() != root) root = root.getCause();
            redirect.addFlashAttribute("error", root.getMessage());
            return "redirect:/register";
        }
    }
}
