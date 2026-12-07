package mk.ukim.finki.phd.web.enrollment.enrollment;

import mk.ukim.finki.phd.model.enrollment.StudyContractSignature;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.model.exceptions.EnrollmentAlreadyConfirmedException;
import mk.ukim.finki.phd.service.enrollment.EnrollmentService;
import mk.ukim.finki.phd.model.exceptions.EnrollmentWindowClosedException;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.SignatoryRole;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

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
        if (candidate) {
            var applications = enrollment.acceptedApplicationsForCandidate(username);
            model.addAttribute("applications", applications);
            // Which of them already have a договор, so the row can link to it instead of
            // offering to generate a second one.
            model.addAttribute("withContract", enrollment.applicationIdsWithContract(
                    applications.stream().map(a -> a.getId()).toList()));
        } else {
            model.addAttribute("applications", enrollment.contractsAwaitingEnrollment(
                    currentUser.role().orElseThrow(), username));
            model.addAttribute("withContract", Set.of());
        }
        return "enrollment/list";
    }

    @GetMapping("/{applicationId}")
    public String detail(@PathVariable Long applicationId, Model model, RedirectAttributes redirect) {
        if (currentUser.role().filter(ActorRole.CANDIDATE::equals).isPresent()
                && enrollment.acceptedApplicationsForCandidate(currentUser.requireUsername()).stream()
                .noneMatch(a -> a.getId().equals(applicationId))) {
            throw new AccessDeniedException("this application belongs to another candidate");
        }
        // Refuses a staff actor bound to other programmes (V36) — AccessDeniedException, 403.
        var found = enrollment.contractForDisplay(applicationId,
                currentUser.role().orElseThrow(), currentUser.requireUsername());
        if (found.isEmpty()) {
            // No договор yet — the candidate generates it from the list; don't 500 at them.
            redirect.addFlashAttribute("errorKey", "enrollment.error.noContract");
            return "redirect:/enrollment";
        }
        var contract = found.get();
        model.addAttribute("contract", contract);
        List<StudyContractSignature> signatures = enrollment.signaturesFor(applicationId);
        // Keyed by signatory role so the template can look one up per Art. 32(2) row without
        // a SpEL selection — inside `?[...]` the root is the element, not the model.
        model.addAttribute("signaturesByRole", signatures.stream().collect(
                Collectors.toMap(StudyContractSignature::getSignatoryRole, Function.identity())));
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

    @PostMapping("/{applicationId}/unsign")
    public String unsign(@PathVariable Long applicationId, RedirectAttributes redirect) {
        try {
            enrollment.withdrawSignature(applicationId, currentUser.role().orElseThrow(),
                    currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "enrollment.signatureWithdrawn");
        } catch (EnrollmentAlreadyConfirmedException e) {
            redirect.addFlashAttribute("errorKey", "enrollment.error.signaturesFinal");
        } catch (AccessDeniedException e) {
            redirect.addFlashAttribute("errorKey", "enrollment.error.notSignatory");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", "enrollment.error.withdraw");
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
        } catch (EnrollmentWindowClosedException e) {
            redirect.addFlashAttribute("errorKey", "enrollment.error.windowClosed");
        } catch (TransitionNotAllowedException e) {
            redirect.addFlashAttribute("errorKey", enrollmentTransitionErrorKey(e));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("errorKey", "enrollment.error.matriculationRequired");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", "enrollment.error.failed");
        }
        return "redirect:/enrollment/" + applicationId;
    }

    /** Keep database guard failures actionable instead of labelling every rejection a missing signature. */
    private String enrollmentTransitionErrorKey(TransitionNotAllowedException exception) {
        String message = exception.getMessage();
        for (Throwable cause = exception.getCause(); cause != null; cause = cause.getCause()) {
            if (cause.getMessage() != null) {
                message = (message == null ? "" : message) + " " + cause.getMessage();
            }
        }
        String normalized = message == null ? "" : message.toLowerCase(java.util.Locale.ROOT);
        if (normalized.contains("mentor's final consent")) {
            return "enrollment.error.finalMentorConsent";
        }
        if (normalized.contains("fully-signed study contract")) {
            return "enrollment.error.signaturesRequired";
        }
        return "enrollment.error.transitionRejected";
    }
}
