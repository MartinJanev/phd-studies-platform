package mk.ukim.finki.phd.web.call;

import mk.ukim.finki.phd.repository.StudyProgramRepository;
import mk.ukim.finki.phd.service.CallService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Управување со конкурс — creating one, adding programmes, publishing. */
@Controller
@RequestMapping("/calls")
public class CallController {

    private final CallService calls;
    private final StudyProgramRepository studyPrograms;

    public CallController(CallService calls, StudyProgramRepository studyPrograms) {
        this.calls = calls;
        this.studyPrograms = studyPrograms;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("calls", calls.allCalls());
        return "call/list";
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model) {
        model.addAttribute("call", calls.call(id));
        model.addAttribute("programmes", calls.programmesOf(id));
        model.addAttribute("allStudyPrograms", studyPrograms.findAll());
        return "call/detail";
    }

    @PostMapping
    public String create(@RequestParam String academicYear,
                         @RequestParam String name,
                         @RequestParam(required = false) String nameEn,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate teachingStartsOn,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate submissionDeadline,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate preliminaryListDate,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate appealDeadline,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate finalListDate,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate enrollmentDeadline,
                         RedirectAttributes redirect) {
        try {
            var created = calls.createCall(academicYear, name, nameEn, teachingStartsOn,
                    endOfDay(submissionDeadline), endOfDay(preliminaryListDate), endOfDay(appealDeadline),
                    endOfDay(finalListDate), endOfDay(enrollmentDeadline));
            return "redirect:/calls/" + created.getId();
        } catch (RuntimeException e) {
            // Deadline order, the academic-year format and one-per-year are DB rules.
            redirect.addFlashAttribute("error", rootMessage(e));
            return "redirect:/calls";
        }
    }

    @PostMapping("/{id}/programmes")
    public String addProgramme(@PathVariable Long id,
                               @RequestParam Long studyProgramId,
                               @RequestParam int availableSlots,
                               @RequestParam BigDecimal tuitionAmount,
                               @RequestParam BigDecimal ectsMin,
                               @RequestParam BigDecimal ectsMinIntegrated,
                               @RequestParam BigDecimal gpaMin,
                               @RequestParam(required = false) BigDecimal gpaMinException,
                               @RequestParam(defaultValue = "B2") String englishLevelMin,
                               RedirectAttributes redirect) {
        try {
            calls.addProgramme(id, studyProgramId, availableSlots, tuitionAmount, ectsMin,
                    ectsMinIntegrated, gpaMin, gpaMinException, englishLevelMin);
            redirect.addFlashAttribute("notice", "Студиската програма е додадена.");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("error", rootMessage(e));
        }
        return "redirect:/calls/" + id;
    }

    @PostMapping("/{id}/publish")
    public String publish(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            calls.publish(id);
            redirect.addFlashAttribute("notice", "Конкурсот е објавен.");
        } catch (RuntimeException e) {
            // Art. 20(4): at least five months before teaching starts.
            redirect.addFlashAttribute("error", rootMessage(e));
        }
        return "redirect:/calls/" + id;
    }

    /** Deadlines are entered as dates; store them as end of that day, local time. */
    private static java.time.Instant endOfDay(LocalDate d) {
        return LocalDateTime.of(d, java.time.LocalTime.of(23, 59)).atZone(ZoneId.systemDefault()).toInstant();
    }

    private static String rootMessage(Throwable t) {
        Throwable root = t;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        return root.getMessage() == null ? t.toString() : root.getMessage().strip();
    }
}
