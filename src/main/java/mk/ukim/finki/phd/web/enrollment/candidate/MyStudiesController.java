package mk.ukim.finki.phd.web.enrollment.candidate;

import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.enrollment.StudentRecordsService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** The doctoral student's own record, read-only: their progress (PSF-72) and what they have paid (PSF-74). */
@Controller
public class MyStudiesController {
    private final StudentRecordsService records;
    private final CurrentUser currentUser;

    public MyStudiesController(StudentRecordsService records, CurrentUser currentUser) {
        this.records = records;
        this.currentUser = currentUser;
    }

    @GetMapping("/my/studies")
    public String studies(Model model) {
        model.addAttribute("studies", records.myStudies(currentUser.requireUsername()));
        return "candidate/studies";
    }

    @GetMapping("/my/payments")
    public String payments(Model model) {
        model.addAttribute("payments", records.myPayments(currentUser.requireUsername()));
        return "candidate/payments";
    }
}
