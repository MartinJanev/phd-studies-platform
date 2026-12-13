package mk.ukim.finki.phd.web.common;

import mk.ukim.finki.phd.repository.common.HomeRepository;
import mk.ukim.finki.phd.service.common.CurrentUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.Map;

@Controller
public class HomeController {
    private final HomeRepository home;
    private final CurrentUser currentUser;

    public HomeController(HomeRepository home, CurrentUser currentUser) {
        this.home = home;
        this.currentUser = currentUser;
    }

    @GetMapping("/")
    public String home(Model model) {
        model.addAttribute("notices", currentUser.user()
                .filter(u -> u.getCandidate() != null || u.getMentor() != null)
                .map(u -> home.notices(u.getId())).orElseGet(Map::of));
        model.addAttribute("seminars", home.seminars());
        model.addAttribute("agendas", home.conferences(true));
        model.addAttribute("results", home.results());
        return "home";
    }

    @GetMapping("/conferences")
    public String conferences(Model model) {
        model.addAttribute("agendas", home.conferences(false));
        return "activities/conferences";
    }
}
