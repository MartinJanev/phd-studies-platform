package mk.ukim.finki.phd.web.enrollment.records;

import mk.ukim.finki.phd.repository.enrollment.StudentRecordsRepository.NewPayment;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.enrollment.StudentRecordsService;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;

/** The служба's side of the student file: confirmed payments (PSF-74) and course results (RC.17b). */
@Controller
@RequestMapping("/records")
public class StudentRecordsController {
    private final StudentRecordsService records;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public StudentRecordsController(StudentRecordsService records, CurrentUser currentUser, ErrorKeys errorKeys) {
        this.records = records;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("students", records.students());
        return "records/list";
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable long id, Model model) {
        model.addAttribute("student", records.student(id));
        model.addAttribute("kept", records.keptBy(currentUser.role().orElseThrow()));
        model.addAttribute("payments", records.payments(id));
        model.addAttribute("courses", records.courses(id));
        model.addAttribute("today", LocalDate.now());
        return "records/detail";
    }

    @PostMapping("/{id}/payments")
    public String recordPayment(@PathVariable long id, @ModelAttribute NewPayment payment, RedirectAttributes redirect) {
        try {
            records.recordPayment(id, payment, currentUser.role().orElseThrow(), currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "records.payment.saved");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "records.error.payment"));
        }
        return "redirect:/records/" + id;
    }

    @PostMapping("/{id}/courses/{enrolmentId}/result")
    public String recordResult(@PathVariable long id, @PathVariable long enrolmentId, @RequestParam String outcome,
                               @RequestParam(required = false) Short grade, @RequestParam String recordRef,
                               RedirectAttributes redirect) {
        try {
            records.recordResult(id, enrolmentId, outcome, grade, recordRef,
                    currentUser.role().orElseThrow(), currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "records.result.saved");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "records.error.result"));
        }
        return "redirect:/records/" + id + "#courses";
    }

    @PostMapping("/{id}/courses/{enrolmentId}/reenrol")
    public String reenrol(@PathVariable long id, @PathVariable long enrolmentId, RedirectAttributes redirect) {
        try {
            records.reenrol(id, enrolmentId, currentUser.role().orElseThrow(), currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "records.reenrol.saved");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "records.error.reenrol"));
        }
        return "redirect:/records/" + id + "#courses";
    }
}
