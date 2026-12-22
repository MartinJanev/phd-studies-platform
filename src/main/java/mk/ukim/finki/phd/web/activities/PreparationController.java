package mk.ukim.finki.phd.web.activities;

import mk.ukim.finki.phd.service.activities.PreparationService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.charset.StandardCharsets;

@Controller
public class PreparationController {
    private final PreparationService service;
    private final CurrentUser user;
    private final ErrorKeys errors;

    public PreparationController(PreparationService service, CurrentUser user, ErrorKeys errors) {
        this.service = service;
        this.user = user;
        this.errors = errors;
    }

    @GetMapping("/my/preparation")
    public String student(Model model) {
        model.addAttribute("recipients", service.recipients(user.requireUsername()));
        return page(model, true);
    }

    @GetMapping("/mentor/preparation")
    public String mentor(Model model) {
        return page(model, false);
    }

    private String page(Model model, boolean student) {
        model.addAttribute("studentView", student);
        model.addAttribute("materials", service.visible(user.requireUsername()));
        return "activities/preparation";
    }

    @PostMapping("/my/preparation")
    public String share(@RequestParam long studentId, @RequestParam long mentorId,
                        @RequestParam MultipartFile file, RedirectAttributes redirect) {
        try {
            service.share(user.requireUsername(), studentId, mentorId, file);
            redirect.addFlashAttribute("noticeKey", "prep.shared");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errors.of(e, "prep.failed"));
        }
        return "redirect:/my/preparation";
    }

    @GetMapping({"/my/preparation/{id}", "/mentor/preparation/{id}"})
    public ResponseEntity<InputStreamResource> download(@PathVariable long id) {
        var doc = service.download(user.requireUsername(), id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(doc.fileName(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(doc.contentType()))
                .body(new InputStreamResource(doc.content()));
    }
}
