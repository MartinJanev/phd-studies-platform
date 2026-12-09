package mk.ukim.finki.phd.web.enrollment.mentor;

import mk.ukim.finki.phd.model.admission.MentorConsent;
import mk.ukim.finki.phd.model.common.Application;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * One candidate on the mentor's screen: the application, both Art. 31 consents as far as
 * they are recorded, and which of the two — if either — the mentor can act on now.
 *
 * <p>The stage is derived from the application's status rather than chosen by the mentor:
 * <ul>
 *   <li><b>INITIAL</b> („при конкурирање“) while the application is still before the
 *       прелиминарна листа — V3 refuses {@code PRELIMINARY_ACCEPTED} without it;</li>
 *   <li><b>FINAL</b> („по прием“) at {@code FINAL_ACCEPTED} — V3 refuses {@code ENROLLED}
 *       without it.</li>
 * </ul>
 * Outside those two windows nothing is offered: the consent has either done its work (a
 * transition already relied on it) or the application is closed. Changing a consent after
 * the transition that needed it is the open item in {@code regulations-audit.md}; the screen
 * does not invite it. The service still accepts it, so this is a UI rule, not a guard.
 *
 * @param application  the candidate's application
 * @param initial      the INITIAL consent, or {@code null} if none is recorded
 * @param finalConsent the FINAL consent, or {@code null} if none is recorded
 * @param dueStage     {@code "INITIAL"}, {@code "FINAL"} or {@code null} when nothing can be done
 */
public record MentorCandidateRow(Application application,
                                 MentorConsent initial,
                                 MentorConsent finalConsent,
                                 String dueStage) {

    /** Before the прелиминарна листа: the window for the initial consent. */
    static final Set<String> INITIAL_WINDOW = Set.of(
            "DRAFT", "SUBMITTED", "UNDER_ADMINISTRATIVE_REVIEW", "UNDER_ACADEMIC_REVIEW",
            "ELIGIBLE", "RANKED");

    /** On the конечна листа, not yet enrolled: the window for the final consent. */
    static final Set<String> FINAL_WINDOW = Set.of("FINAL_ACCEPTED");

    /** The consent for the stage that is due, or {@code null} — also when nothing is due. */
    public MentorConsent dueConsent() {
        if ("INITIAL".equals(dueStage)) return initial;
        if ("FINAL".equals(dueStage)) return finalConsent;
        return null;
    }

    /** Something is due and the mentor has not answered it yet. */
    public boolean awaiting() {
        return dueStage != null && dueConsent() == null;
    }

    /** Subject selection opens on the конечна листа (V24). */
    public boolean subjectsOpen() {
        String status = application.getStatus();
        return "FINAL_ACCEPTED".equals(status) || "ENROLLED".equals(status);
    }

    static String dueStageFor(String status) {
        if (INITIAL_WINDOW.contains(status)) return "INITIAL";
        if (FINAL_WINDOW.contains(status)) return "FINAL";
        return null;
    }

    /** One row per application, in the order given; consents matched by application id. */
    static List<MentorCandidateRow> of(List<Application> applications, Collection<MentorConsent> consents) {
        // mentor_consent_app_stage_uq (V3): at most one row per (application, stage).
        Map<Long, Map<String, MentorConsent>> byApplication = consents.stream()
                .collect(Collectors.groupingBy(c -> c.getApplication().getId(),
                        Collectors.toMap(MentorConsent::getStage, c -> c, (a, b) -> b)));
        return applications.stream()
                .map(a -> {
                    Map<String, MentorConsent> mine = byApplication.getOrDefault(a.getId(), Map.of());
                    return new MentorCandidateRow(a, mine.get("INITIAL"), mine.get("FINAL"),
                            dueStageFor(a.getStatus()));
                })
                .toList();
    }
}
