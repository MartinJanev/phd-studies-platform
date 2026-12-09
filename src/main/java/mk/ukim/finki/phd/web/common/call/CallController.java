package mk.ukim.finki.phd.web.common.call;

import mk.ukim.finki.phd.web.common.ErrorKeys;
import mk.ukim.finki.phd.repository.common.StudyProgramRepository;
import mk.ukim.finki.phd.model.exceptions.CallNotDeletableException;
import mk.ukim.finki.phd.service.common.CallService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.admission.MentorService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * Управување со конкурс — the coordinator's setup: creating a конкурс, stating its
 * Art. 20(5) elements, adding programmes, configuring the required documents and the
 * accredited-mentor list, and driving the lifecycle through to ARCHIVED.
 *
 * <p>Every rule this screen appears to enforce is really enforced one layer down: the
 * lifecycle order, Art. 20(4)'s five months and Art. 20(3)'s "листа на ментори утврдена
 * пред објавување" are all database rules (V1, V15). The controller's job is to give
 * those refusals a readable message.
 */
@Controller
@RequestMapping("/calls")
public class CallController {

    private final CallService calls;
    private final MentorService mentors;
    private final StudyProgramRepository studyPrograms;
    private final ErrorKeys errorKeys;
    private final CurrentUser currentUser;

    public CallController(CallService calls, MentorService mentors, StudyProgramRepository studyPrograms,
                          ErrorKeys errorKeys, CurrentUser currentUser) {
        this.calls = calls;
        this.mentors = mentors;
        this.studyPrograms = studyPrograms;
        this.errorKeys = errorKeys;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("calls", calls.allCalls());
        return "call/list";
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model) {
        var call = calls.call(id);
        model.addAttribute("call", call);
        model.addAttribute("programmes", calls.programmesOf(id));
        model.addAttribute("allStudyPrograms", studyPrograms.findAll());
        model.addAttribute("nextStatus", calls.nextStatus(call.getStatus()));
        model.addAttribute("editable", "DRAFT".equals(call.getStatus()));
        // Art. 20(1): what still needs an English version before it can be published (TX.19).
        model.addAttribute("missingEnglish",
                "DRAFT".equals(call.getStatus()) ? calls.missingEnglish(id) : List.of());
        return "call/detail";
    }

    @PostMapping
    public String create(@RequestParam String academicYear,
                         @RequestParam String name,
                         @RequestParam(required = false) String nameEn,
                         @RequestParam String organizerUnit,
                         @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate teachingStartsOn,
                         @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate submissionDeadline,
                         @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate preliminaryListDate,
                         @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate appealDeadline,
                         @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate appealDecisionDeadline,
                         @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate finalListDate,
                         @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate enrollmentDeadline,
                         RedirectAttributes redirect) {
        try {
            var created = calls.createCall(academicYear, name, nameEn, organizerUnit, teachingStartsOn,
                    endOfDay(submissionDeadline), endOfDay(preliminaryListDate), endOfDay(appealDeadline),
                    endOfDay(appealDecisionDeadline), endOfDay(finalListDate), endOfDay(enrollmentDeadline));
            return "redirect:/calls/" + created.getId();
        } catch (RuntimeException e) {
            // Deadline order, the academic-year format and one-per-year are DB rules. The
            // ordering one is reachable by hand — the picker greys those dates out, but a
            // typed date or a client without JavaScript still gets here — so it earns a real
            // message (constraint.call_deadline_order_ck) rather than the raw constraint text.
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "calls.error.create"));
            return "redirect:/calls";
        }
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            calls.deleteDraft(id);
            redirect.addFlashAttribute("noticeKey", "calls.deleted");
        } catch (CallNotDeletableException e) {
            redirect.addFlashAttribute("errorKey",
                    e.isPublished() ? "calls.error.deletePublished" : "calls.error.deleteHasApplications");
        }
        return "redirect:/calls";
    }

    /** Art. 20(5): организатор/единица, критериуми за селекција, други елементи. */
    @PostMapping("/{id}/details")
    public String updateDetails(@PathVariable Long id,
                                @RequestParam String organizerUnit,
                                @RequestParam(required = false) String selectionCriteria,
                                @RequestParam(required = false) String otherElements,
                                RedirectAttributes redirect) {
        try {
            calls.updateArt20Fields(id, organizerUnit, selectionCriteria, otherElements);
            redirect.addFlashAttribute("noticeKey", "calls.detailsSaved");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "calls.error.details"));
        }
        return "redirect:/calls/" + id;
    }

    /** Art. 20(1): the English version of the конкурс's own texts (TX.19). DRAFT only. */
    @PostMapping("/{id}/english")
    public String updateEnglish(@PathVariable Long id,
                                @RequestParam(required = false) String nameEn,
                                @RequestParam(required = false) String organizerUnitEn,
                                @RequestParam(required = false) String selectionCriteriaEn,
                                @RequestParam(required = false) String otherElementsEn,
                                RedirectAttributes redirect) {
        try {
            calls.updateEnglishText(id, nameEn, organizerUnitEn, selectionCriteriaEn, otherElementsEn);
            redirect.addFlashAttribute("noticeKey", "calls.detailsSaved");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "calls.error.details"));
        }
        return "redirect:/calls/" + id + "#english";
    }

    /**
     * The рокови, while the конкурс is still a draft (TX.6). Same wire format and the same
     * end-of-day reading as {@link #create}; V33 refuses the change once it is published.
     */
    @PostMapping("/{id}/schedule")
    public String updateSchedule(@PathVariable Long id,
                                 @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate teachingStartsOn,
                                 @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate submissionDeadline,
                                 @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate preliminaryListDate,
                                 @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate appealDeadline,
                                 @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate appealDecisionDeadline,
                                 @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate finalListDate,
                                 @RequestParam @DateTimeFormat(pattern = "dd.MM.yyyy") LocalDate enrollmentDeadline,
                                 RedirectAttributes redirect) {
        try {
            calls.updateSchedule(id, teachingStartsOn, endOfDay(submissionDeadline),
                    endOfDay(preliminaryListDate), endOfDay(appealDeadline), endOfDay(appealDecisionDeadline),
                    endOfDay(finalListDate), endOfDay(enrollmentDeadline));
            redirect.addFlashAttribute("noticeKey", "calls.scheduleSaved");
        } catch (RuntimeException e) {
            // Out of order arrives as constraint.call_deadline_order_ck, a конкурс that is no
            // longer a draft as calls.error.scheduleNotDraft — both already say why.
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "calls.error.schedule"));
        }
        return "redirect:/calls/" + id + "#schedule";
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
                               @RequestParam(required = false) String gpaExceptionConditions,
                               @RequestParam(defaultValue = "B2") String englishLevelMin,
                               @RequestParam(required = false) Short studyDurationYears,
                               RedirectAttributes redirect) {
        try {
            calls.addProgramme(id, studyProgramId, new CallService.ProgrammeConfig(
                    availableSlots, tuitionAmount, ectsMin, ectsMinIntegrated, gpaMin, gpaMinException,
                    englishLevelMin, studyDurationYears, null, null, null, gpaExceptionConditions));
            redirect.addFlashAttribute("noticeKey", "calls.programmeAdded");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "calls.error.programme"));
        }
        return "redirect:/calls/" + id;
    }

    /** One step along DRAFT → PUBLISHED → ACTIVE → CLOSED → ARCHIVED (V15 judges it). */
    @PostMapping("/{id}/advance")
    public String advance(@PathVariable Long id, @RequestParam String toStatus,
                          RedirectAttributes redirect) {
        try {
            calls.advance(id, toStatus, currentUser.requireUsername());
            redirect.addFlashAttribute("noticeKey", "calls.advanced." + toStatus);
        } catch (RuntimeException e) {
            // Art. 20(3)/20(4) refusals arrive from the database already in Macedonian,
            // citing the article — more useful to the coordinator than a generic key.
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "calls.error.advance"));
        }
        return "redirect:/calls/" + id;
    }

    // ---------------------------------------------------------------------
    // One programme within the конкурс: its Art. 20(5) prose, its documents,
    // and its accredited mentors.
    // ---------------------------------------------------------------------

    @GetMapping("/{id}/programmes/{cspId}")
    public String programme(@PathVariable Long id, @PathVariable Long cspId, Model model) {
        var csp = calls.callStudyProgram(cspId);
        model.addAttribute("call", csp.getCall());
        model.addAttribute("programme", csp);
        model.addAttribute("documents", calls.documentConfiguration(cspId));
        model.addAttribute("requirements", CallService.DocumentRequirement.values());
        model.addAttribute("editable", "DRAFT".equals(csp.getCall().getStatus()));
        return "call/programme";
    }

    /** Art. 25: which documents this конкурс/programme asks for, and which are mandatory. */
    @PostMapping("/{id}/programmes/{cspId}/documents")
    public String configureDocuments(@PathVariable Long id, @PathVariable Long cspId,
                                     @RequestParam("code") List<String> codes,
                                     @RequestParam("requirement") List<String> requirements,
                                     RedirectAttributes redirect) {
        try {
            calls.configureRequiredDocuments(cspId, codes, requirements);
            redirect.addFlashAttribute("noticeKey", "calls.documentsSaved");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "calls.error.documents"));
        }
        return "redirect:/calls/" + id + "/programmes/" + cspId;
    }

    /** Art. 20(1): one programme's texts in English (TX.19, RC.19). DRAFT only. */
    @PostMapping("/{id}/programmes/{cspId}/text-en")
    public String updateProgrammeTextEn(@PathVariable Long id, @PathVariable Long cspId,
                                        @RequestParam(required = false) String otherFeesEn,
                                        @RequestParam(required = false) String admissionConditionsEn,
                                        @RequestParam(required = false) String additionalConditionsEn,
                                        @RequestParam(required = false) String gpaExceptionConditionsEn,
                                        RedirectAttributes redirect) {
        try {
            calls.updateProgrammeTextEn(cspId, otherFeesEn, admissionConditionsEn, additionalConditionsEn,
                    gpaExceptionConditionsEn);
            redirect.addFlashAttribute("noticeKey", "calls.detailsSaved");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "calls.error.text"));
        }
        return "redirect:/calls/" + id + "/programmes/" + cspId + "#english";
    }

    /** Art. 20(5) per-programme prose: другите давачки, услови, дополнителни услови. */
    @PostMapping("/{id}/programmes/{cspId}/text")
    public String updateProgrammeText(@PathVariable Long id, @PathVariable Long cspId,
                                      @RequestParam(required = false) String otherFees,
                                      @RequestParam(required = false) String admissionConditions,
                                      @RequestParam(required = false) String additionalConditions,
                                      RedirectAttributes redirect) {
        try {
            calls.updateProgrammeText(cspId, otherFees, admissionConditions, additionalConditions);
            redirect.addFlashAttribute("noticeKey", "calls.detailsSaved");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "calls.error.text"));
        }
        return "redirect:/calls/" + id + "/programmes/" + cspId;
    }

    @GetMapping("/{id}/programmes/{cspId}/mentors")
    public String mentors(@PathVariable Long id, @PathVariable Long cspId, Model model) {
        var csp = calls.callStudyProgram(cspId);
        model.addAttribute("call", csp.getCall());
        model.addAttribute("programme", csp);
        model.addAttribute("accredited", mentors.accreditedFor(cspId));
        model.addAttribute("available", mentors.availableToAccredit(cspId));
        return "call/mentors";
    }

    /** "број на места по ментор" — accredit, or change an existing slot count. */
    @PostMapping("/{id}/programmes/{cspId}/mentors")
    public String accredit(@PathVariable Long id, @PathVariable Long cspId,
                           @RequestParam Long mentorId, @RequestParam int slots,
                           RedirectAttributes redirect) {
        try {
            mentors.accredit(cspId, mentorId, slots);
            redirect.addFlashAttribute("noticeKey", "calls.mentorSaved");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "calls.error.accredit"));
        }
        return "redirect:/calls/" + id + "/programmes/" + cspId + "/mentors";
    }

    @PostMapping("/{id}/programmes/{cspId}/mentors/{mentorId}/withdraw")
    public String withdraw(@PathVariable Long id, @PathVariable Long cspId, @PathVariable Long mentorId,
                           RedirectAttributes redirect) {
        try {
            mentors.withdrawAccreditation(cspId, mentorId);
            redirect.addFlashAttribute("noticeKey", "calls.mentorWithdrawn");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorKey", errorKeys.of(e, "calls.error.withdraw"));
        }
        return "redirect:/calls/" + id + "/programmes/" + cspId + "/mentors";
    }

    /** Deadlines are entered as dates; store them as end of that day, local time. */
    private static java.time.Instant endOfDay(LocalDate d) {
        return LocalDateTime.of(d, java.time.LocalTime.of(23, 59)).atZone(ZoneId.systemDefault()).toInstant();
    }

}
