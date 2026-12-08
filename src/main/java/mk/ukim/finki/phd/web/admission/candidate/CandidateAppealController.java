package mk.ukim.finki.phd.web.admission.candidate;

import mk.ukim.finki.phd.model.exceptions.AppealAlreadyFiledException;
import mk.ukim.finki.phd.service.admission.AppealService;
import mk.ukim.finki.phd.model.exceptions.AppealWindowClosedException;
import mk.ukim.finki.phd.service.admission.CandidateApplicationService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Set;

/**
 * The candidate's приговор (Art. 28). Lives under {@code /my/**}, which
 * {@code SecurityConfig} already restricts to {@code CANDIDATE}; the acting user always
 * comes from {@link CurrentUser}.
 */
@Controller
@RequestMapping("/my")
public class CandidateAppealController {

    /**
     * The four {@code appeal_type} rows (V8), for the dropdown.
     *
     * <p>ponytail: a literal list, not a lookup entity. V8 says the set extends by
     * {@code INSERT}, so a fifth type would not appear here until this becomes an entity +
     * repository like {@code DocumentType}. Cheap to upgrade, and nothing breaks meanwhile —
     * the FK refuses anything not in the table.
     */
    private static final List<String> APPEAL_TYPES =
            List.of("ELIGIBILITY", "RANKING", "PROCEDURAL", "OTHER");

    /**
     * Outcomes that may be appealed. The authority is V2's {@code allowed_transition}
     * (edges T11/T12) and it refuses anything else whatever this screen renders; this only
     * decides whether to offer the form. Reading A of Art. 28(1) — see
     * open-regulatory-questions.md #2.
     */
    private static final Set<String> APPEALABLE = Set.of("PRELIMINARY_REJECTED", "INELIGIBLE");

    private final AppealService appeals;
    private final CandidateApplicationService applications;
    private final CurrentUser currentUser;

    public CandidateAppealController(AppealService appeals,
                                     CandidateApplicationService applications,
                                     CurrentUser currentUser) {
        this.appeals = appeals;
        this.applications = applications;
        this.currentUser = currentUser;
    }

    @GetMapping("/applications/{id}/appeal")
    public String appeal(@PathVariable Long id, Model model) {
        String username = currentUser.requireUsername();
        var application = applications.myApplication(id, username);

        model.addAttribute("app", application);
        model.addAttribute("appeal", appeals.myAppeal(id, username).orElse(null));
        model.addAttribute("evidence", appeals.evidence(id, username));
        model.addAttribute("appealTypes", APPEAL_TYPES);
        model.addAttribute("appealable", APPEALABLE.contains(application.getStatus()));
        return "candidate/appeal";
    }

    @PostMapping("/applications/{id}/appeal")
    public String file(@PathVariable Long id,
                       @RequestParam String appealTypeCode,
                       @RequestParam(required = false) String rationale,
                       @RequestParam(required = false) MultipartFile evidence,
                       RedirectAttributes redirect) {
        if (!StringUtils.hasText(rationale)) {
            // Art. 28(2): во писмена форма. The service refuses it too — this is only here
            // so the candidate gets the precise reason.
            redirect.addFlashAttribute("errorKey", "my.appeal.error.rationaleRequired");
            return "redirect:/my/applications/" + id + "/appeal";
        }
        try {
            appeals.file(id, currentUser.requireUsername(), appealTypeCode, rationale, evidence);
            redirect.addFlashAttribute("noticeKey", "my.appeal.filedOk");
        } catch (AppealAlreadyFiledException e) {
            redirect.addFlashAttribute("errorKey", "my.appeal.error.alreadyFiled");
        } catch (AppealWindowClosedException e) {
            redirect.addFlashAttribute("errorKey", "my.appeal.error.windowClosed");
        } catch (TransitionNotAllowedException e) {
            // Not an outcome V2 allows contesting (edges T11/T12).
            redirect.addFlashAttribute("errorKey", "my.appeal.error.notAppealable");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", "my.appeal.error.failed");
        }
        return "redirect:/my/applications/" + id + "/appeal";
    }

    @PostMapping("/applications/{id}/appeal/documents")
    public String attachEvidence(@PathVariable Long id,
                                 @RequestParam MultipartFile file,
                                 RedirectAttributes redirect) {
        try {
            appeals.attachEvidence(id, currentUser.requireUsername(), file);
            redirect.addFlashAttribute("noticeKey", "my.appeal.evidenceAdded");
        } catch (RuntimeException e) {
            // A disallowed format is refused by the database (FK to allowed_document_format).
            redirect.addFlashAttribute("errorKey", "my.appeal.error.evidenceFailed");
        }
        return "redirect:/my/applications/" + id + "/appeal";
    }

    @GetMapping("/appeal-documents/{docId}")
    public ResponseEntity<InputStreamResource> download(@PathVariable Long docId) {
        var doc = appeals.download(docId, currentUser.requireUsername());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + doc.fileName() + "\"")
                .contentType(MediaType.parseMediaType(doc.contentType()))
                .body(new InputStreamResource(doc.content()));
    }
}
