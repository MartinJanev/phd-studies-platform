package mk.ukim.finki.phd.web.admission.appeals;

import mk.ukim.finki.phd.repository.admission.MentorConsentRepository;
import mk.ukim.finki.phd.model.exceptions.AppealAlreadyDecidedException;
import mk.ukim.finki.phd.service.admission.AppealService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Советот на студиската програма rules on приговори (Art. 28(2)). The route is gated to
 * {@code SP_COUNCIL}; the acting role still comes from {@link CurrentUser}, because the URL
 * rule is only a coarse outer gate and the real check is per transition.
 */
@Controller
@RequestMapping("/appeals")
public class AppealController {

    private final AppealService appeals;
    private final MentorConsentRepository mentorConsents;
    private final CurrentUser currentUser;

    public AppealController(AppealService appeals,
                            MentorConsentRepository mentorConsents,
                            CurrentUser currentUser) {
        this.appeals = appeals;
        this.mentorConsents = mentorConsents;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String inbox(Model model) {
        model.addAttribute("appeals", appeals.awaitingDecision());
        model.addAttribute("evidenceCounts", appeals.evidenceCounts());
        // TX.20: each приговор against the конкурс's рок за одлучување (Art. 30). A missed рок
        // is flagged, not enforced — the decision is still owed to the candidate (V41).
        model.addAttribute("now", java.time.Instant.now());
        return "appeals/inbox";
    }

    @GetMapping("/{id}")
    public String decide(@PathVariable Long id, Model model) {
        var appeal = appeals.forDecision(id);
        model.addAttribute("appeal", appeal);
        model.addAttribute("evidence", appeals.evidenceFor(id));
        // Art. 31 consent is one of V3's gates on acceptance, so show it before the совет
        // clicks: an upheld приговор against a candidate with no consent is refused by the
        // database, and that is confusing to discover afterwards.
        model.addAttribute("mentorConsent", mentorConsents
                .findByApplicationIdAndStage(appeal.getApplication().getId(), "INITIAL")
                .map(c -> Boolean.TRUE.equals(c.getGranted()))
                .orElse(false));
        return "appeals/decide";
    }

    @PostMapping("/{id}/decide")
    public String decide(@PathVariable Long id,
                         @RequestParam String decision,
                         @RequestParam(required = false) String decisionRationale,
                         RedirectAttributes redirect) {
        try {
            appeals.decide(id, decision, decisionRationale,
                    currentUser.role().orElseThrow(), currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "appeals.decidedOk");
            return "redirect:/appeals";
        } catch (AppealAlreadyDecidedException e) {
            redirect.addFlashAttribute("errorKey", "appeals.error.alreadyDecided");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("errorKey", "appeals.error.rationaleRequired");
        } catch (TransitionNotAllowedException e) {
            // On acceptance this is normally one of V3's Art. 20(3)/31 gates — no mentor,
            // no consent, or no free place. The message names them; we do not parse the
            // database's text to find out which.
            redirect.addFlashAttribute("errorKey", "ACCEPTED".equals(decision)
                    ? "appeals.error.acceptRefused"
                    : "appeals.error.transition");
        }
        return "redirect:/appeals/" + id;
    }

    @GetMapping("/documents/{docId}")
    public ResponseEntity<InputStreamResource> download(@PathVariable Long docId) {
        var doc = appeals.downloadAsCouncil(docId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + doc.fileName() + "\"")
                .contentType(MediaType.parseMediaType(doc.contentType()))
                .body(new InputStreamResource(doc.content()));
    }
}
