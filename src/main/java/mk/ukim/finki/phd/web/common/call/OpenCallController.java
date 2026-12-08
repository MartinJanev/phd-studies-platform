package mk.ukim.finki.phd.web.common.call;

import mk.ukim.finki.phd.service.common.CallService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The конкурс as the public sees it (Art. 20(1): the Конкурс is published on the websites
 * of the University and the organizers, in Macedonian and in English).
 *
 * <p>Deliberately open to anyone, logged in or not — a конкурс nobody can read is not
 * published. Applying still requires an account, and the "Пријави се" link goes through
 * the login page like any other candidate screen.
 *
 * <p>Separate from {@link CallController} because that one lives at {@code /calls}, which
 * SecurityConfig restricts to the coordinator and the совет. This is the read-only half.
 */
@Controller
@RequestMapping("/open-calls")
public class OpenCallController {

    private final CallService calls;

    public OpenCallController(CallService calls) {
        this.calls = calls;
    }

    @GetMapping
    public String open(Model model) {
        // Grouped by конкурс: Art. 26(1) publishes per programme, but a candidate reads
        // one конкурс with its programmes under it, not a flat list of programmes.
        Map<Long, List<mk.ukim.finki.phd.model.common.CallStudyProgram>> byCall = new LinkedHashMap<>();
        for (var programme : calls.openProgrammes()) {
            byCall.computeIfAbsent(programme.getCall().getId(), k -> new java.util.ArrayList<>())
                    .add(programme);
        }
        model.addAttribute("groups", byCall.values());
        return "call/open";
    }
}
