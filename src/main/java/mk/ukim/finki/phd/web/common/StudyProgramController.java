package mk.ukim.finki.phd.web.common;

import mk.ukim.finki.phd.repository.common.StudyProgramRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class StudyProgramController {

    private final StudyProgramRepository studyPrograms;

    public StudyProgramController(StudyProgramRepository studyPrograms) {
        this.studyPrograms = studyPrograms;
    }

    @GetMapping("/study-programs")
    public String list(Model model) {
        model.addAttribute("studyPrograms", studyPrograms.findAll(Sort.by("code")));
        return "study-program/list";
    }
}
