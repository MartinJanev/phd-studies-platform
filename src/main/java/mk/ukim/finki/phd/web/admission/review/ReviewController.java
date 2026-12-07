package mk.ukim.finki.phd.web.admission.review;

import mk.ukim.finki.phd.service.admission.AdministrativeReviewService;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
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
 * The paperwork gate. The acting user and role always come from {@link CurrentUser} —
 * never from a request parameter, per the "never hardcode an actor role" rule.
 *
 * <p>Reads carry the actor too: a координатор sees only the programmes assigned to them
 * (V36), and the service answers anything else with {@code AccessDeniedException} — 403.
 */
@Controller
@RequestMapping("/review")
public class ReviewController {

    private final AdministrativeReviewService review;
    private final CurrentUser currentUser;

    public ReviewController(AdministrativeReviewService review, CurrentUser currentUser) {
        this.review = review;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String index() {
        return "redirect:/review/queue";
    }

    @GetMapping("/queue")
    public String queue(Model model) {
        model.addAttribute("applications", review.submittedApplications(role(), user()));
        return "review/queue";
    }

    @GetMapping("/applications/{id}")
    public String detail(@PathVariable Long id, Model model) {
        model.addAttribute("app", review.applicationDetail(id, role(), user()));
        model.addAttribute("priorEducation", review.priorEducation(id, role(), user()));
        model.addAttribute("requiredDocuments", review.requiredDocuments(id, role(), user()));
        return "review/detail";
    }

    /** Art. 25: checking the documents is this gate's job, so it has to be able to open them. */
    @GetMapping("/documents/{docId}")
    public ResponseEntity<InputStreamResource> download(@PathVariable Long docId) {
        var doc = review.download(docId, role(), user());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"" + doc.fileName() + "\"")
                .contentType(MediaType.parseMediaType(
                        doc.contentType() == null ? "application/octet-stream" : doc.contentType()))
                .body(new InputStreamResource(doc.content()));
    }

    @PostMapping("/applications/{id}/to-academic")
    public String toAcademic(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            review.passToAcademicReview(id, currentUser.role().orElseThrow(), currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "review.detail.toAcademicOk");
            // Decided: the application has left this reviewer's queue, so send them back
            // to it rather than leaving them stranded on a detail page for a case that's
            // no longer theirs to act on.
            return "redirect:/review/queue";
        } catch (TransitionNotAllowedException e) {
            redirect.addFlashAttribute("errorKey", "review.error.transition");
            return "redirect:/review/applications/" + id;
        }
    }

    @PostMapping("/applications/{id}/reject")
    public String reject(@PathVariable Long id, @RequestParam String note, RedirectAttributes redirect) {
        try {
            review.rejectIncompleteDocuments(id, currentUser.role().orElseThrow(), currentUser.requireUsername(), note);
            redirect.addFlashAttribute("noticeKey", "review.detail.rejectOk");
            // As above: rejected means INELIGIBLE, off this reviewer's plate — back to the queue.
            return "redirect:/review/queue";
        } catch (IllegalArgumentException e) {
            // No note, or blank — rejectIncompleteDocuments refuses before it transitions.
            // Nothing changed, so stay on the detail page: that's where the form is.
            redirect.addFlashAttribute("errorKey", "review.error.reasonRequired");
            return "redirect:/review/applications/" + id;
        } catch (TransitionNotAllowedException e) {
            redirect.addFlashAttribute("errorKey", "review.error.transition");
            return "redirect:/review/applications/" + id;
        }
    }

    private ActorRole role() {
        return currentUser.role().orElseThrow();
    }

    private String user() {
        return currentUser.requireUsername();
    }
}
