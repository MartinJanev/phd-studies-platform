package mk.ukim.finki.phd.web.candidate;

import mk.ukim.finki.phd.repository.CallStudyProgramRepository;
import mk.ukim.finki.phd.service.CandidateApplicationService;
import mk.ukim.finki.phd.service.CurrentUser;
import mk.ukim.finki.phd.service.DuplicateApplicationException;
import mk.ukim.finki.phd.workflow.TransitionNotAllowedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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

    private final CandidateApplicationService service;
    private final CallStudyProgramRepository callStudyPrograms;
    private final CurrentUser currentUser;

    public CandidateApplicationController(CandidateApplicationService service,
                                          CallStudyProgramRepository callStudyPrograms,
                                          CurrentUser currentUser) {
        this.service = service;
        this.callStudyPrograms = callStudyPrograms;
        this.currentUser = currentUser;
    }

    @GetMapping("/applications")
    public String list(Model model) {
        model.addAttribute("applications", service.myApplications(currentUser.requireUsername()));
        model.addAttribute("openProgrammes", callStudyPrograms.findAllForDisplay());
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
        model.addAttribute("priorEducation", service.priorEducation(id, username));
        return "candidate/application-detail";
    }

    @PostMapping("/applications/{id}/prior-education")
    public String addPriorEducation(@PathVariable Long id,
                                    @RequestParam String kind,
                                    @RequestParam String institution,
                                    @RequestParam String programName,
                                    @RequestParam BigDecimal ects,
                                    @RequestParam BigDecimal gpa,
                                    @RequestParam(defaultValue = "false") boolean taughtInEnglish,
                                    @RequestParam LocalDate completedOn,
                                    RedirectAttributes redirect) {
        try {
            service.addPriorEducation(id, currentUser.requireUsername(), kind, institution,
                    programName, ects, gpa, taughtInEnglish, completedOn);
        } catch (RuntimeException e) {
            // e.g. the same cycle declared twice, or a GPA outside 5–10 — the DB rejects it.
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/my/applications/" + id;
    }

    @PostMapping("/applications/{id}/submit")
    public String submit(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            service.submit(id, currentUser.requireUsername());
            redirect.addFlashAttribute("submitted", true);
        } catch (TransitionNotAllowedException | IllegalStateException e) {
            // Past the deadline, missing mandatory documents, or not a draft any more.
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/my/applications/" + id;
    }
}
