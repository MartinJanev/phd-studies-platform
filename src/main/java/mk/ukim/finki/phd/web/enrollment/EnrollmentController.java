package mk.ukim.finki.phd.web.enrollment;

import mk.ukim.finki.phd.service.CurrentUser;
import mk.ukim.finki.phd.service.EnrollmentService;
import mk.ukim.finki.phd.workflow.ActorRole;
import mk.ukim.finki.phd.workflow.SignatoryRole;
import mk.ukim.finki.phd.workflow.TransitionNotAllowedException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Contract preparation, Art. 32 signatures, and the candidate's final enrollment. */
@Controller
@RequestMapping("/enrollment")
public class EnrollmentController {
    private final EnrollmentService enrollment;
    private final CurrentUser currentUser;

    public EnrollmentController(EnrollmentService enrollment, CurrentUser currentUser) {
        this.enrollment = enrollment;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String index(Model model) {
        String username = currentUser.requireUsername();
        boolean candidate = currentUser.role().filter(ActorRole.CANDIDATE::equals).isPresent();
        model.addAttribute("candidate", candidate);
        model.addAttribute("applications", candidate
                ? enrollment.acceptedApplicationsForCandidate(username)
                : enrollment.contractsAwaitingEnrollment());
        return "enrollment/list";
    }

    @GetMapping("/{applicationId}")
    public String detail(@PathVariable Long applicationId, Model model) {
        if (currentUser.role().filter(ActorRole.CANDIDATE::equals).isPresent()
                && enrollment.acceptedApplicationsForCandidate(currentUser.requireUsername()).stream()
                .noneMatch(a -> a.getId().equals(applicationId))) {
            throw new AccessDeniedException("this application belongs to another candidate");
        }
        var contract = enrollment.contractForDisplay(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no study contract for application " + applicationId));
        model.addAttribute("contract", contract);
        model.addAttribute("signatures", enrollment.signaturesFor(applicationId));
        model.addAttribute("dossier", enrollment.dossierForDisplay(applicationId).orElse(null));
        model.addAttribute("canSign", currentUser.role().flatMap(SignatoryRole::forActor).orElse(null));
        model.addAttribute("candidate", currentUser.role().filter(ActorRole.CANDIDATE::equals).isPresent());
        return "enrollment/detail";
    }

    @PostMapping("/{applicationId}/contract")
    public String generate(@PathVariable Long applicationId,
                           @RequestParam(required = false) String note,
                           RedirectAttributes redirect) {
        try {
            enrollment.generateContract(applicationId, currentUser.requireUsername(), note);
            redirect.addFlashAttribute("noticeKey", "enrollment.contractGenerated");
            return "redirect:/enrollment/" + applicationId;
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", "enrollment.error.contract");
            return "redirect:/enrollment";
        }
    }

    @PostMapping("/{applicationId}/sign")
    public String sign(@PathVariable Long applicationId, RedirectAttributes redirect) {
        try {
            enrollment.sign(applicationId, currentUser.role().orElseThrow(), currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "enrollment.signed");
        } catch (AccessDeniedException e) {
            redirect.addFlashAttribute("errorKey", "enrollment.error.notSignatory");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", "enrollment.error.sign");
        }
        return "redirect:/enrollment/" + applicationId;
    }

    @PostMapping("/{applicationId}/confirm")
    public String confirm(@PathVariable Long applicationId,
                          @RequestParam String matriculationNumber,
                          RedirectAttributes redirect) {
        try {
            enrollment.enroll(applicationId, currentUser.requireUsername(), matriculationNumber);
            redirect.addFlashAttribute("noticeKey", "enrollment.confirmed");
        } catch (TransitionNotAllowedException e) {
            redirect.addFlashAttribute("errorKey", "enrollment.error.signaturesRequired");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("errorKey", "enrollment.error.matriculationRequired");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", "enrollment.error.failed");
        }
        return "redirect:/enrollment/" + applicationId;
    }
}
