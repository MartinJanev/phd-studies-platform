package mk.ukim.finki.phd.web.admission.board;

import mk.ukim.finki.phd.model.admission.AdmissionList;
import mk.ukim.finki.phd.model.admission.AdmissionListEntry;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.service.common.CallService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.model.exceptions.FinalListNotReadyException;
import mk.ukim.finki.phd.service.admission.FinalListService;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Optional;

@Controller
@RequestMapping("/board")
public class BoardController {

    private final CallService callService;
    private final FinalListService finalListService;
    private final ApplicationRepository applicationRepository;
    private final CurrentUser currentUser;
    private final mk.ukim.finki.phd.service.admission.MentorService mentorService;

    public BoardController(CallService callService,
                           FinalListService finalListService,
                           ApplicationRepository applicationRepository,
                           CurrentUser currentUser,
                           mk.ukim.finki.phd.service.admission.MentorService mentorService) {
        this.mentorService = mentorService;
        this.callService = callService;
        this.finalListService = finalListService;
        this.applicationRepository = applicationRepository;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String index() {
        return "redirect:/board/programmes";
    }

    @GetMapping("/programmes")
    public String programmes(Model model) {
        List<Call> calls = callService.allCalls();
        model.addAttribute("calls", calls);
        model.addAttribute("callService", callService);
        return "board/index";
    }

    @GetMapping("/programmes/{id}")
    public String detail(@PathVariable Long id, Model model) {
        CallStudyProgram csp = callService.callStudyProgram(id);
        model.addAttribute("csp", csp);
        // Art. 8: the board confirms the list of mentors before the конкурс is published (V47).
        model.addAttribute("mentorList", mentorService.accreditedFor(id));

        Optional<AdmissionList> finalList = finalListService.getFinalList(id);
        model.addAttribute("finalList", finalList.orElse(null));

        if (finalList.isPresent()) {
            List<AdmissionListEntry> entries = finalListService.getFinalListEntries(finalList.get().getId());
            model.addAttribute("finalListEntries", entries);

            List<Application> finalRejected = applicationRepository.findByCallStudyProgramIdAndStatus(id, ApplicationStatus.FINAL_REJECTED.name());
            model.addAttribute("finalRejected", finalRejected);
        } else {
            model.addAttribute("blocking", finalListService.blockingCandidatures(id));
            List<Application> prelimAccepted = finalListService.getPreliminaryAccepted(id);
            List<Application> prelimRejected = applicationRepository.findByCallStudyProgramIdAndStatus(id, ApplicationStatus.PRELIMINARY_REJECTED.name());
            List<Application> ineligible = applicationRepository.findByCallStudyProgramIdAndStatus(id, ApplicationStatus.INELIGIBLE.name());

            model.addAttribute("prelimAccepted", prelimAccepted);
            model.addAttribute("prelimRejected", prelimRejected);
            model.addAttribute("ineligible", ineligible);
        }

        return "board/detail";
    }

    @PostMapping("/programmes/{id}/confirm-mentors")
    public String confirmMentorList(@PathVariable Long id, RedirectAttributes redirect) {
        mentorService.confirmMentorList(id, currentUser.requireUsername());
        redirect.addFlashAttribute("noticeKey", "board.mentorList.done");
        return "redirect:/board/programmes/" + id;
    }

    @PostMapping("/programmes/{id}/confirm")
    public String confirmFinalList(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            finalListService.confirmFinalList(id, currentUser.role().orElseThrow(), currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "board.finalListConfirmed");
        } catch (FinalListNotReadyException e) {
            redirect.addFlashAttribute("errorKey", "board.error.notReady");
        } catch (IllegalStateException e) {
            redirect.addFlashAttribute("errorKey", "board.error.alreadyConfirmed");
        } catch (TransitionNotAllowedException e) {
            redirect.addFlashAttribute("errorKey", "board.error.transition");
        }
        return "redirect:/board/programmes/" + id;
    }

    @PostMapping("/programmes/{id}/publish")
    public String publishFinalList(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            finalListService.publishFinalList(id, currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "board.finalListPublished");
        } catch (IllegalStateException e) {
            redirect.addFlashAttribute("errorKey", "board.error.alreadyPublished");
        }
        return "redirect:/board/programmes/" + id;
    }
}
