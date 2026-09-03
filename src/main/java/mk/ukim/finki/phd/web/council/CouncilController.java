package mk.ukim.finki.phd.web.council;

import mk.ukim.finki.phd.eligibility.EligibilityEvaluation;
import mk.ukim.finki.phd.eligibility.EnglishProofStatus;
import mk.ukim.finki.phd.eligibility.HumanDecision;
import mk.ukim.finki.phd.service.AcademicGateClosedException;
import mk.ukim.finki.phd.service.AcademicReviewService;
import mk.ukim.finki.phd.service.CurrentUser;
import mk.ukim.finki.phd.workflow.TransitionNotAllowedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * The academic gate (Art. 21–22; spec Фаза 3).
 *
 * <p>Reached by both the координатор and the совет: the specification assigns this check to
 * one in its validation section and to the other in its use-case list, so V12 grants the
 * transitions to both and {@code SecurityConfig} admits both to {@code /council/**}. The
 * acting role always comes from {@link CurrentUser} — never a request parameter, and never a
 * constant — so whichever way the professor settles it, this code does not change.
 */
@Controller
@RequestMapping("/council")
public class CouncilController {

    private final AcademicReviewService academicReview;
    private final CurrentUser currentUser;

    public CouncilController(AcademicReviewService academicReview, CurrentUser currentUser) {
        this.academicReview = academicReview;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String index() {
        return "redirect:/council/queue";
    }

    @GetMapping("/queue")
    public String queue(Model model) {
        model.addAttribute("applications", academicReview.awaitingAcademicReview());
        return "council/queue";
    }

    @GetMapping("/decided")
    public String decided(Model model) {
        model.addAttribute("applications", academicReview.decidedApplications());
        return "council/decided";
    }

    @GetMapping("/applications/{id}")
    public String eligibility(@PathVariable Long id, Model model) {
        model.addAttribute("eligibilityCase", academicReview.caseFor(id));
        return "council/eligibility";
    }

    @PostMapping("/applications/{id}/save")
    public String save(@PathVariable Long id,
                       @RequestParam EnglishProofStatus englishProof,
                       @RequestParam HumanDecision appropriateness,
                       @RequestParam HumanDecision additionalConditions,
                       RedirectAttributes redirect) {
        try {
            academicReview.saveAssessment(id, englishProof, appropriateness, additionalConditions,
                    currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "council.saved.assessment");
        } catch (AcademicGateClosedException e) {
            redirect.addFlashAttribute("errorKey", "council.error.gateClosed");
        }
        // Always back to the same screen: saving is not concluding, and there is more to do.
        return "redirect:/council/applications/" + id;
    }

    @PostMapping("/applications/{id}/decide")
    public String decide(@PathVariable Long id,
                         @RequestParam EnglishProofStatus englishProof,
                         @RequestParam HumanDecision appropriateness,
                         @RequestParam HumanDecision additionalConditions,
                         RedirectAttributes redirect) {
        try {
            EligibilityEvaluation evaluation = academicReview.decide(
                    id, englishProof, appropriateness, additionalConditions,
                    currentUser.role().orElseThrow(), currentUser.requireUsername());

            if (evaluation.outcome().isEmpty()) {
                // Nothing failed and something is still open, so there is no decision to make
                // yet. The work is saved; the reviewer stays where the remaining work is.
                redirect.addFlashAttribute("noticeKey", "council.saved.pending");
                return "redirect:/council/applications/" + id;
            }

            redirect.addFlashAttribute("noticeKey", switch (evaluation.outcome().get()) {
                case ELIGIBLE -> "council.decided.eligible";
                case ELIGIBLE_WITH_EXCEPTION -> "council.decided.eligibleWithException";
                case INELIGIBLE -> "council.decided.ineligible";
            });
            // Decided either way, the application has left this queue — same reasoning as
            // the administrative gate: don't strand the reviewer on a case that has moved on.
            return "redirect:/council/queue";

        } catch (AcademicGateClosedException e) {
            redirect.addFlashAttribute("errorKey", "council.error.gateClosed");
            return "redirect:/council/applications/" + id;
        } catch (TransitionNotAllowedException e) {
            redirect.addFlashAttribute("errorKey", "council.error.transition");
            return "redirect:/council/applications/" + id;
        }
    }
}
