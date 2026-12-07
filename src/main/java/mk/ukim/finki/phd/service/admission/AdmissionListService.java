package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.model.admission.AdmissionList;
import mk.ukim.finki.phd.model.admission.AdmissionListEntry;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.enumerations.ActorRole;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The прелиминарни листи (Art. 26, 27) — ranking the eligible candidates and forming the two
 * lists the совет publishes.
 *
 * <p><strong>Ranking is a human act and this service does not compute it.</strong> Art. 27(1)
 * forms the list «врз основа на условите и критериумите, утврдени со овој Правилник и со
 * Конкурсот», and those criteria live in {@code call.selection_criteria} as free text — one
 * конкурс may weigh a research proposal, another an interview. Inventing a formula here would
 * be inventing law. The screen therefore shows the совет what Art. 21 computed and takes the
 * order from them.
 *
 * <p><strong>Two lists, not one</strong> (Art. 26): the листа на примени, and a посебна листа
 * for those failing «условите <em>и</em> критериумите» — which is why it holds both the
 * ineligible and those who ranked below the available places. Both are published showing
 * шифра only (Art. 26(3), invariant 1).
 */
public interface AdmissionListService {

    /**
     * The programmes of one конкурс this actor may form lists for. A role bound to a study
     * programme (V36 — today the координатор) gets its own; everyone else gets them all.
     */
    List<CallStudyProgram> programmesFor(Long callId, ActorRole role, String actorUser);

    /**
     * Everything the preliminary-lists screen needs for one programme. Like the two writing
     * methods below, refused with {@code AccessDeniedException} for an actor bound to other
     * programmes.
     */
    PreliminaryView preliminary(Long callStudyProgramId, ActorRole role, String actorUser);

    /**
     * Rank the eligible candidates and form both lists, in one transaction.
     *
     * <p>{@code ranks} maps application id to a place, and must cover every ELIGIBLE
     * candidature exactly once with the numbers 1..n — a ranking with a gap or a tie is not a
     * ranking, and the совет has to resolve it rather than the code guessing.
     *
     * <p>The places available decide where the line falls: the first {@code availableSlots}
     * become PRELIMINARY_ACCEPTED and go on the листа на примени; the rest join the ineligible
     * on the посебна листа. Mentor capacity (V3) can move that line further up and will refuse
     * the transition if it does — the whole build then rolls back rather than half-forming.
     *
     * <p>Neither list is published by this. Forming and publishing are separate acts.
     */
    void buildPreliminaryLists(Long callStudyProgramId, Map<Long, Integer> ranks,
                               ActorRole role, String actorUser);

    /**
     * Publish one of the two lists. One way: V7 freezes a published list and its entries, and
     * from here Art. 28's appeal window runs against what was published.
     */
    AdmissionList publish(Long callStudyProgramId, String listType, ActorRole role, String actorUser);

    /**
     * @param admitted        the листа на примени, once formed
     * @param rejected        the посебна листа (Art. 26(2)), once formed
     * @param admittedEntries entries of the листа на примени, in rank order
     * @param rejectedEntries entries of the посебна листа
     * @param toRank          eligible candidatures awaiting a place — empty once formed
     * @param ineligible      candidatures that failed the conditions, bound for the посебна листа
     * @param availableSlots  Art. 20(5)'s places, which is where the line falls
     * @param blocking        candidatures still under review, per status; forming is refused
     *                        while this is non-empty (V21)
     */
    record PreliminaryView(Optional<AdmissionList> admitted,
                           Optional<AdmissionList> rejected,
                           List<AdmissionListEntry> admittedEntries,
                           List<AdmissionListEntry> rejectedEntries,
                           List<Candidate> toRank,
                           List<Application> ineligible,
                           int availableSlots,
                           Map<String, Long> blocking) {

        public boolean formed() {
            return admitted.isPresent() || rejected.isPresent();
        }
    }

    /**
     * One eligible candidature awaiting a place, with the facts Art. 21 computed so the совет
     * can rank on something better than a name.
     */
    record Candidate(Application application, BigDecimal totalEcts, BigDecimal lowestGpa,
                     boolean withException) {}
}
