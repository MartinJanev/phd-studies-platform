package mk.ukim.finki.phd.web.progress;

import mk.ukim.finki.phd.model.enumerations.HoldGround;
import mk.ukim.finki.phd.model.enumerations.StudentEndReason;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.progress.StudentStatusService;
import mk.ukim.finki.phd.web.common.ErrorKeys;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;

/**
 * The staff side of a doctoral student's status (RC.15): мирување, прекин, престанок and the
 * extension of the рок. Each change is recorded as the logged-in account in its acting role.
 */
@Controller
@RequestMapping("/students")
public class StudentStatusController {

    private final StudentStatusService statuses;
    private final CurrentUser currentUser;
    private final ErrorKeys errorKeys;

    public StudentStatusController(StudentStatusService statuses, CurrentUser currentUser, ErrorKeys errorKeys) {
        this.statuses = statuses;
        this.currentUser = currentUser;
        this.errorKeys = errorKeys;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("students", statuses.students(
                currentUser.role().orElseThrow(), currentUser.requireUsername()));
        return "students/list";
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model) {
        // Refused (403) for a координатор bound to other programmes — V36.
        model.addAttribute("detail", statuses.detail(id,
                currentUser.role().orElseThrow(), currentUser.requireUsername()));
        model.addAttribute("grounds", HoldGround.values());
        model.addAttribute("endReasons", StudentEndReason.values());
        model.addAttribute("today", LocalDate.now());
        return "students/detail";
    }

    @PostMapping("/{id}/semester")
    public String semester(@PathVariable Long id, @RequestParam short semester, @RequestParam String note,
                           RedirectAttributes redirect) {
        return act(id, redirect, "students.semester.saved", () -> statuses.recordSemester(id, semester, note,
                currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @PostMapping("/{id}/hold")
    public String hold(@PathVariable Long id, @RequestParam HoldGround ground, @RequestParam String decisionRef,
                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startedOn,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expectedEndOn,
                       RedirectAttributes redirect) {
        return act(id, redirect, "students.notice.onHold", () -> statuses.putOnHold(id, ground, decisionRef,
                startedOn, expectedEndOn, currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @PostMapping("/{id}/resume")
    public String resume(@PathVariable Long id,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate on,
                         @RequestParam(required = false) String note, RedirectAttributes redirect) {
        return act(id, redirect, "students.notice.resumed", () -> statuses.resume(id, on, note,
                currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @PostMapping("/{id}/interrupt")
    public String interrupt(@PathVariable Long id, @RequestParam(required = false) String note,
                            RedirectAttributes redirect) {
        return act(id, redirect, "students.notice.interrupted", () -> statuses.interrupt(id, note,
                currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @PostMapping("/{id}/end")
    public String end(@PathVariable Long id, @RequestParam StudentEndReason reason,
                      @RequestParam(required = false) String note, RedirectAttributes redirect) {
        return act(id, redirect, "students.notice.ended", () -> statuses.end(id, reason, note,
                currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    @PostMapping("/{id}/extend")
    public String extend(@PathVariable Long id, @RequestParam int months, @RequestParam String decisionRef,
                         RedirectAttributes redirect) {
        return act(id, redirect, "students.notice.extended", () -> statuses.extendDeadline(id, months,
                decisionRef, currentUser.role().orElseThrow(), currentUser.requireUsername()));
    }

    private String act(Long id, RedirectAttributes redirect, String noticeKey, Runnable action) {
        try {
            action.run();
            redirect.addFlashAttribute("noticeKey", noticeKey);
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "students.error.failed"));
        }
        return "redirect:/students/" + id;
    }
}
