package mk.ukim.finki.phd.web.admission.council;

import mk.ukim.finki.phd.eligibility.EligibilityEvaluation;
import mk.ukim.finki.phd.model.enumerations.EnglishProofStatus;
import mk.ukim.finki.phd.model.enumerations.HumanDecision;
import mk.ukim.finki.phd.model.exceptions.AcademicGateClosedException;
import mk.ukim.finki.phd.service.admission.AcademicReviewService;
import mk.ukim.finki.phd.service.admission.AdmissionListService;
import mk.ukim.finki.phd.service.common.CallService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.LinkedHashMap;
import java.util.Map;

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
    private final AdmissionListService admissionLists;
    private final CallService calls;
    private final CurrentUser currentUser;

    public CouncilController(AcademicReviewService academicReview,
                             AdmissionListService admissionLists,
                             CallService calls,
                             CurrentUser currentUser) {
        this.academicReview = academicReview;
        this.admissionLists = admissionLists;
        this.calls = calls;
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

    // ── Прелиминарни листи (Art. 26, 27) ────────────────────────────────────────────────

    @GetMapping("/programmes")
    public String programmes(Model model) {
        model.addAttribute("calls", calls.allCalls());
        model.addAttribute("callService", calls);
        return "council/programmes";
    }

    @GetMapping("/programmes/{cspId}")
    public String preliminary(@PathVariable Long cspId, Model model) {
        model.addAttribute("csp", calls.callStudyProgram(cspId));
        model.addAttribute("view", admissionLists.preliminary(cspId));
        return "council/preliminary";
    }

    /**
     * The ranking arrives as rank_<applicationId>=<place>. Art. 27(1) leaves the order to the
     * совет, so the form carries their numbers and the service refuses anything that is not a
     * complete 1..n — a gap or a tie is an unfinished decision, not something to guess at.
     */
    @PostMapping("/programmes/{cspId}/form")
    public String formLists(@PathVariable Long cspId,
                            @RequestParam Map<String, String> params,
                            RedirectAttributes redirect) {
        Map<Long, Integer> ranks = new LinkedHashMap<>();
        try {
            for (Map.Entry<String, String> e : params.entrySet()) {
                if (e.getKey().startsWith("rank_")) {
                    ranks.put(Long.valueOf(e.getKey().substring("rank_".length())),
                            Integer.valueOf(e.getValue().trim()));
                }
            }
        } catch (NumberFormatException e) {
            redirect.addFlashAttribute("errorKey", "council.lists.error.ranking");
            return "redirect:/council/programmes/" + cspId;
        }

        try {
            admissionLists.buildPreliminaryLists(cspId, ranks,
                    currentUser.role().orElseThrow(), currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "council.lists.formed");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("errorKey", "council.lists.error.ranking");
        } catch (IllegalStateException e) {
            redirect.addFlashAttribute("errorKey", "council.lists.error.alreadyFormed");
        } catch (TransitionNotAllowedException e) {
            redirect.addFlashAttribute("errorKey", "council.error.transition");
        } catch (DataIntegrityViolationException e) {
            // V21 (still under review) or V3 (mentor capacity / places) refused it; the whole
            // build rolled back rather than forming one list and not the other.
            redirect.addFlashAttribute("errorKey", "council.lists.error.refused");
        }
        return "redirect:/council/programmes/" + cspId;
    }

    @PostMapping("/programmes/{cspId}/publish")
    public String publishList(@PathVariable Long cspId, @RequestParam String listType,
                              RedirectAttributes redirect) {
        try {
            admissionLists.publish(cspId, listType, currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "council.lists.published");
        } catch (IllegalStateException | IllegalArgumentException e) {
            redirect.addFlashAttribute("errorKey", "council.lists.error.publish");
        }
        return "redirect:/council/programmes/" + cspId;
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
