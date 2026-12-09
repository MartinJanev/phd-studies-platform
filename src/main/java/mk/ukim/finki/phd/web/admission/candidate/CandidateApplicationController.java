package mk.ukim.finki.phd.web.admission.candidate;

import mk.ukim.finki.phd.web.common.ErrorKeys;
import mk.ukim.finki.phd.service.common.CallService;
import mk.ukim.finki.phd.repository.common.DocumentTypeRepository;
import mk.ukim.finki.phd.service.admission.CandidateApplicationService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.model.exceptions.DuplicateApplicationException;
import mk.ukim.finki.phd.model.exceptions.MissingDocumentsException;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The candidate's own applications. The acting user always comes from {@link CurrentUser}
 * — never from a request parameter, or a candidate could act as someone else.
 */
@Controller
@RequestMapping("/my")
public class CandidateApplicationController {

    // Adding a prior study, a document or a mentor sends you back to the same long page, and
    // landing at the top means scrolling to where you were every single time — worst when
    // adding several documents in a row. Each of those posts returns to its own section.
    // Submitting or deleting the application is not anchored: those change what the page
    // means, and the top is where the new state is announced.

    private final CandidateApplicationService service;
    private final CallService calls;
    private final DocumentTypeRepository documentTypes;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public CandidateApplicationController(CandidateApplicationService service,
                                          CallService calls,
                                          DocumentTypeRepository documentTypes,
                                          CurrentUser currentUser, ErrorKeys errorKeys) {
        this.service = service;
        this.calls = calls;
        this.documentTypes = documentTypes;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    @GetMapping("/applications")
    public String list(@RequestParam(required = false) Long programme, Model model) {
        model.addAttribute("applications", service.myApplications(currentUser.requireUsername()));
        // Only конкурси actually open for application — see CallService.openProgrammes().
        model.addAttribute("openProgrammes", calls.openProgrammes());
        // Set when the candidate arrived from the public "Отворени конкурси" screen.
        model.addAttribute("chosenProgramme", programme);
        return "candidate/applications";
    }

    @PostMapping("/applications")
    public String create(@RequestParam Long callStudyProgramId,
                         @RequestParam(required = false) String researchInterest,
                         RedirectAttributes redirect) {
        try {
            var created = service.createDraft(currentUser.requireUsername(), callStudyProgramId, researchInterest);
            return "redirect:/my/applications/" + created.getId();
        } catch (DuplicateApplicationException e) {
            redirect.addFlashAttribute("errorKey", "my.applications.duplicate");
            return "redirect:/my/applications";
        }
    }

    @GetMapping("/applications/{id}")
    public String detail(@PathVariable Long id, Model model) {
        String username = currentUser.requireUsername();
        // NOTE: not "application" — that is a reserved Thymeleaf implicit variable
        // (the servlet context), which silently shadows a model attribute of that name.
        model.addAttribute("app", service.myApplication(id, username));
        model.addAttribute("history", service.statusHistory(id, username));
        model.addAttribute("priorEducation", service.priorEducation(id, username));
        model.addAttribute("documents", service.documents(id, username));
        model.addAttribute("requiredDocuments", service.requiredDocuments(id, username));
        model.addAttribute("documentTypes", documentTypes.findAllByOrderBySortOrderAsc());
        model.addAttribute("availableMentors", service.availableMentors(id, username));
        return "candidate/application-detail";
    }

    @PostMapping("/applications/{id}/mentor")
    public String proposeMentor(@PathVariable Long id,
                                @RequestParam(required = false) Long mentorId,
                                RedirectAttributes redirect) {
        try {
            service.proposeMentor(id, currentUser.requireUsername(), mentorId);
            redirect.addFlashAttribute("noticeKey", "candidate.notice.mentorSaved");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "candidate.error.mentor"));
        }
        return "redirect:/my/applications/" + id + "#mentor";
    }

    @PostMapping("/applications/{id}/delete")
    public String deleteDraft(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            service.deleteDraft(id, currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "candidate.notice.draftDeleted");
            return "redirect:/my/applications";
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "candidate.error.deleteDraft"));
            return "redirect:/my/applications/" + id;
        }
    }

    @PostMapping("/applications/{id}/documents")
    public String upload(@PathVariable Long id,
                         @RequestParam String documentTypeCode,
                         @RequestParam MultipartFile file,
                         RedirectAttributes redirect) {
        try {
            service.uploadDocument(id, currentUser.requireUsername(), documentTypeCode, file);
            redirect.addFlashAttribute("noticeKey", "candidate.notice.documentUploaded");
        } catch (RuntimeException e) {
            // A disallowed format is refused by the database (FK to allowed_document_format).
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "candidate.error.upload"));
        }
        return "redirect:/my/applications/" + id + "#documents";
    }

    @PostMapping("/applications/{id}/documents/{docId}/delete")
    public String deleteDocument(@PathVariable Long id, @PathVariable Long docId,
                                 RedirectAttributes redirect) {
        try {
            service.deleteDocument(docId, currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "candidate.notice.documentDeleted");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "candidate.error.deleteDocument"));
        }
        return "redirect:/my/applications/" + id + "#documents";
    }

    @GetMapping("/documents/{docId}")
    public ResponseEntity<InputStreamResource> download(@PathVariable Long docId) {
        var doc = service.download(docId, currentUser.requireUsername());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + doc.fileName() + "\"")
                .contentType(MediaType.parseMediaType(doc.contentType()))
                .body(new InputStreamResource(doc.content()));
    }


    @PostMapping("/applications/{id}/prior-education")
    public String addPriorEducation(@PathVariable Long id,
                                    @RequestParam String kind,
                                    @RequestParam String institution,
                                    @RequestParam String programName,
                                    @RequestParam BigDecimal ects,
                                    @RequestParam BigDecimal gpa,
                                    @RequestParam(defaultValue = "false") boolean taughtInEnglish,
                                    @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate completedOn,
                                    RedirectAttributes redirect) {
        try {
            service.addPriorEducation(id, currentUser.requireUsername(), kind, institution,
                    programName, ects, gpa, taughtInEnglish, completedOn);
        } catch (RuntimeException e) {
            // e.g. the same cycle declared twice, or a GPA outside 5–10 — the DB rejects it.
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "candidate.error.priorEducation"));
        }
        return "redirect:/my/applications/" + id + "#prior-education";
    }

    @PostMapping("/applications/{id}/prior-education/{peId}")
    public String updatePriorEducation(@PathVariable Long id,
                                       @PathVariable Long peId,
                                       @RequestParam String kind,
                                       @RequestParam String institution,
                                       @RequestParam String programName,
                                       @RequestParam BigDecimal ects,
                                       @RequestParam BigDecimal gpa,
                                       @RequestParam(defaultValue = "false") boolean taughtInEnglish,
                                       @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate completedOn,
                                       RedirectAttributes redirect) {
        try {
            service.updatePriorEducation(id, currentUser.requireUsername(), peId, kind, institution,
                    programName, ects, gpa, taughtInEnglish, completedOn);
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "candidate.error.priorEducation"));
        }
        return "redirect:/my/applications/" + id + "#prior-education-list";
    }

    @PostMapping("/applications/{id}/prior-education/{peId}/delete")
    public String deletePriorEducation(@PathVariable Long id, @PathVariable Long peId,
                                       RedirectAttributes redirect) {
        try {
            service.deletePriorEducation(id, currentUser.requireUsername(), peId);
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "candidate.error.deletePriorEducation"));
        }
        return "redirect:/my/applications/" + id + "#prior-education-list";
    }

    @PostMapping("/applications/{id}/submit")
    public String submit(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            service.submit(id, currentUser.requireUsername());
            redirect.addFlashAttribute("submitted", true);
        } catch (MissingDocumentsException e) {
            // Hand the codes to the view so it can name the documents through the message
            // bundle, rather than showing the database's "APPLICATION_FORM, CV".
            redirect.addFlashAttribute("missingDocuments", e.getMissingDocumentTypeCodes());
        } catch (TransitionNotAllowedException | IllegalStateException e) {
            // Past the deadline, missing mandatory documents, or not a draft any more.
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "candidate.error.submit"));
        }
        return "redirect:/my/applications/" + id;
    }
}
