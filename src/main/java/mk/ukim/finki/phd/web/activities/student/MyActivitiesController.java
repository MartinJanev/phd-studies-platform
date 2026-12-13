package mk.ukim.finki.phd.web.activities.student;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.web.common.ErrorKeys;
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
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * A42.2d: the doctoral student's own Art. 42 obligations. They see each one's state and
 * ECTS, apply to an open event, upload O9-ПДС / O11-ГК and the paper, submit, correct a
 * returned пријава and resubmit, or withdraw.
 */
@Controller
@RequestMapping("/my/activities")
public class MyActivitiesController {

    private final ActivitySubmissionService service;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public MyActivitiesController(ActivitySubmissionService service, CurrentUser currentUser, ErrorKeys errorKeys) {
        this.service = service;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    @GetMapping
    public String overview(Model model) {
        model.addAttribute("mine", service.forStudent(currentUser.requireUsername()).orElse(null));
        return "activities/my";
    }

    @PostMapping("/events/{eventId}/start")
    public String start(@PathVariable Long eventId, @RequestParam String title, RedirectAttributes redirect) {
        try {
            Long id = service.startDraft(eventId, title, currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "activities.my.notice.started");
            return "redirect:/my/activities/" + id;
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "activities.my.error.start"));
            return "redirect:/my/activities";
        }
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model) {
        model.addAttribute("view", service.view(id, currentUser.requireUsername()));
        return "activities/my-submission";
    }

    @PostMapping("/{id}/save")
    public String save(@PathVariable Long id, @RequestParam String title,
                       @RequestParam(required = false) Short pageCount,
                       @RequestParam(required = false) Long prerequisiteSubmissionId, RedirectAttributes redirect) {
        return act(id, redirect, "activities.notice.saved", "activities.my.error.save",
                () -> service.saveDraft(id, title, pageCount, prerequisiteSubmissionId, currentUser.requireUsername()));
    }

    @PostMapping("/{id}/upload")
    public String upload(@PathVariable Long id, @RequestParam String documentType,
                         @RequestParam("file") MultipartFile file, RedirectAttributes redirect) {
        return act(id, redirect, "activities.my.notice.uploaded", "activities.my.error.upload",
                () -> service.upload(id, documentType, file, ActorRole.CANDIDATE, currentUser.requireUsername()));
    }

    @PostMapping("/{id}/submit")
    public String submit(@PathVariable Long id, RedirectAttributes redirect) {
        return act(id, redirect, "activities.my.notice.submitted", "activities.my.error.submit",
                () -> service.submit(id, currentUser.requireUsername()));
    }

    @PostMapping("/{id}/withdraw")
    public String withdraw(@PathVariable Long id, RedirectAttributes redirect) {
        return act(id, redirect, "activities.my.notice.withdrawn", "activities.my.error.withdraw",
                () -> service.withdraw(id, currentUser.requireUsername()));
    }

    @GetMapping("/documents/{docId}")
    public ResponseEntity<InputStreamResource> download(@PathVariable Long docId) {
        var doc = service.download(docId, ActorRole.CANDIDATE, currentUser.requireUsername());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + doc.fileName() + "\"")
                .contentType(MediaType.parseMediaType(doc.contentType()))
                .body(new InputStreamResource(doc.content()));
    }

    private String act(Long id, RedirectAttributes redirect, String noticeKey, String fallback, Runnable action) {
        try {
            action.run();
            redirect.addFlashAttribute("noticeKey", noticeKey);
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, fallback));
        }
        return "redirect:/my/activities/" + id;
    }
}
