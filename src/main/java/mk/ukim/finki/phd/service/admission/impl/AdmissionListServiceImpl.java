package mk.ukim.finki.phd.service.admission.impl;

import mk.ukim.finki.phd.model.admission.AdmissionList;
import mk.ukim.finki.phd.model.admission.AdmissionListEntry;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.admission.PriorEducation;
import mk.ukim.finki.phd.repository.admission.AdmissionListEntryRepository;
import mk.ukim.finki.phd.repository.admission.AdmissionListRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.common.CallStudyProgramMentorRepository;
import mk.ukim.finki.phd.repository.common.CallStudyProgramRepository;
import mk.ukim.finki.phd.repository.admission.PriorEducationRepository;
import mk.ukim.finki.phd.service.admission.AdmissionListService;
import mk.ukim.finki.phd.service.common.ApplicationTransitionService;
import mk.ukim.finki.phd.service.common.ProgrammeAccess;
import mk.ukim.finki.phd.service.common.ProgrammeScope;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import mk.ukim.finki.phd.model.enumerations.RejectionReason;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

@Service
public class AdmissionListServiceImpl implements AdmissionListService {

    static final String ADMITTED = "PRELIMINARY_ADMITTED";
    static final String REJECTED = "PRELIMINARY_REJECTED";

    /** Statuses that have not yet reached an eligibility outcome. V21 refuses the build too. */
    private static final List<ApplicationStatus> BLOCKING = List.of(
            ApplicationStatus.SUBMITTED,
            ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW,
            ApplicationStatus.UNDER_ACADEMIC_REVIEW);

    /** Art. 26(1) „по завршувањето на Конкурсот“: a конкурс in these takes no submission. V40. */
    private static final List<String> CALL_OVER = List.of("CLOSED", "ARCHIVED");

    private final AdmissionListRepository lists;
    private final AdmissionListEntryRepository entries;
    private final ApplicationRepository applications;
    private final PriorEducationRepository priorEducations;
    private final CallStudyProgramRepository callStudyPrograms;
    private final ApplicationTransitionService transitions;
    private final ProgrammeAccess programmeAccess;
    private final CallStudyProgramMentorRepository accreditedMentors;

    public AdmissionListServiceImpl(AdmissionListRepository lists,
                                    AdmissionListEntryRepository entries,
                                    ApplicationRepository applications,
                                    PriorEducationRepository priorEducations,
                                    CallStudyProgramRepository callStudyPrograms,
                                    ApplicationTransitionService transitions,
                                    ProgrammeAccess programmeAccess,
                                    CallStudyProgramMentorRepository accreditedMentors) {
        this.accreditedMentors = accreditedMentors;
        this.lists = lists;
        this.entries = entries;
        this.applications = applications;
        this.priorEducations = priorEducations;
        this.callStudyPrograms = callStudyPrograms;
        this.transitions = transitions;
        this.programmeAccess = programmeAccess;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CallStudyProgram> programmesFor(Long callId, ActorRole role, String actorUser) {
        ProgrammeScope scope = programmeAccess.scopeOf(role, actorUser);
        return callStudyPrograms.findAllForDisplay().stream()
                .filter(csp -> csp.getCall().getId().equals(callId))
                .filter(csp -> scope.covers(csp.getStudyProgram().getId()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PreliminaryView preliminary(Long cspId, ActorRole role, String actorUser) {
        CallStudyProgram csp = programmeInScope(cspId, role, actorUser);

        Optional<AdmissionList> admitted = lists.findByCallStudyProgramIdAndListType(cspId, ADMITTED);
        Optional<AdmissionList> rejected = lists.findByCallStudyProgramIdAndListType(cspId, REJECTED);

        List<Candidate> toRank = new ArrayList<>();
        if (admitted.isEmpty()) {
            for (Application a : byStatusForDisplay(cspId, ApplicationStatus.ELIGIBLE)) {
                toRank.add(candidate(a));
            }
            // Stable, meaningful default order for the screen — the совет reorders from here.
            // Not a ranking: Art. 27(1) leaves that to them, and nothing is stored until they act.
            toRank.sort(Comparator
                    .comparing((Candidate c) -> c.lowestGpa() == null ? BigDecimal.ZERO : c.lowestGpa())
                    .reversed()
                    .thenComparing(c -> c.application().getApplicationCode()));
        }

        Map<String, Long> blocking = new LinkedHashMap<>();
        for (ApplicationStatus s : BLOCKING) {
            long n = byStatus(cspId, s).size();
            if (n > 0) {
                blocking.put(s.name(), n);
            }
        }

        return new PreliminaryView(
                admitted, rejected,
                admitted.map(l -> entries.findByAdmissionListIdForDisplay(l.getId())).orElse(List.of()),
                rejected.map(l -> entries.findByAdmissionListIdForDisplay(l.getId())).orElse(List.of()),
                toRank,
                byStatusForDisplay(cspId, ApplicationStatus.INELIGIBLE),
                csp.getAvailableSlots() == null ? 0 : csp.getAvailableSlots(),
                blocking);
    }

    @Override
    @Transactional
    public void buildPreliminaryLists(Long cspId, Map<Long, Integer> ranks,
                                      ActorRole role, String actorUser) {
        CallStudyProgram csp = programmeInScope(cspId, role, actorUser);
        // Other programmes and successful appeals can reserve the same mentor's places.
        // Hold the database guard's lock before reading capacity or changing application rows.
        callStudyPrograms.lockAdmissionCapacity(cspId);
        if (!CALL_OVER.contains(csp.getCall().getStatus())) {
            throw new IllegalStateException("council.lists.error.callOpen");
        }
        if (lists.findByCallStudyProgramIdAndListType(cspId, ADMITTED).isPresent()
                || lists.findByCallStudyProgramIdAndListType(cspId, REJECTED).isPresent()) {
            throw new IllegalStateException("the прелиминарни листи are already formed");
        }

        List<Application> eligible = byStatus(cspId, ApplicationStatus.ELIGIBLE);
        requireCompleteRanking(eligible, ranks);

        // In the совет's order. This is the only thing that decides who is admitted.
        List<Application> ordered = new ArrayList<>(eligible);
        ordered.sort(Comparator.comparingInt(a -> ranks.get(a.getId())));

        AdmissionList admittedList = newList(csp, ADMITTED);
        AdmissionList rejectedList = newList(csp, REJECTED);

        int slots = csp.getAvailableSlots() == null ? 0 : csp.getAvailableSlots();
        int place = 0;
        int admitted = 0;
        for (Application a : ordered) {
            place++;
            // Art. 27(1) ranks; Art. 20(5)'s places decide where the line falls.
            transitions.transition(a.getId(), ApplicationStatus.RANKED, role, actorUser);
            if (admitted < slots && mentorHasAPlace(cspId, a)) {
                transitions.transition(a.getId(), ApplicationStatus.PRELIMINARY_ACCEPTED, role, actorUser);
                entries.save(entry(admittedList, a, place));
                admitted++;
            } else if (admitted < slots) {
                // RC.14, Art. 20(3): no free place with the proposed mentor. The candidate is not
                // admitted on that mentor and the line moves to the next one, instead of the whole
                // build rolling back on the database's refusal (open question #22).
                transitions.transition(a.getId(), ApplicationStatus.PRELIMINARY_REJECTED, role, actorUser,
                        RejectionReason.NO_MENTOR_CAPACITY, null);
                entries.save(entry(rejectedList, a, place));
            } else {
                transitions.transition(a.getId(), ApplicationStatus.PRELIMINARY_REJECTED, role, actorUser);
                entries.save(entry(rejectedList, a, place));
            }
        }

        // Art. 26(2)'s посебна листа is for those failing условите И критериумите, so the
        // ineligible belong on it too. They keep INELIGIBLE — no transition, nothing to change.
        for (Application a : byStatus(cspId, ApplicationStatus.INELIGIBLE)) {
            entries.save(entry(rejectedList, a, null));
        }
    }

    @Override
    @Transactional
    public AdmissionList publish(Long cspId, String listType, ActorRole role, String actorUser) {
        // Publishing makes no status transition, so V36's database guard never sees it —
        // this is the only place the programme is checked.
        programmeInScope(cspId, role, actorUser);
        if (!ADMITTED.equals(listType) && !REJECTED.equals(listType)) {
            throw new IllegalArgumentException("not a preliminary list type: " + listType);
        }
        AdmissionList list = lists.findByCallStudyProgramIdAndListType(cspId, listType)
                .orElseThrow(() -> new IllegalStateException("that листа has not been formed yet"));
        if (list.isPublished()) {
            throw new IllegalStateException("that листа is already published");
        }
        list.setPublished(true);
        list.setPublishedAt(Instant.now());
        list.setPublishedBy(actorUser);
        return lists.save(list);
    }

    /** Uses the database guard's count after this build's earlier reservations are flushed. */
    private boolean mentorHasAPlace(Long cspId, Application a) {
        if (a.getProposedMentorId() == null) {
            return false;
        }
        Integer free = accreditedMentors.freePlaces(cspId, a.getProposedMentorId(), a.getId());
        return free != null && free > 0;
    }

    /** The programme, or a refusal: an actor bound to other programmes has no business here. */
    private CallStudyProgram programmeInScope(Long cspId, ActorRole role, String actorUser) {
        CallStudyProgram csp = callStudyPrograms.findById(cspId)
                .orElseThrow(() -> new IllegalArgumentException("no programme " + cspId));
        programmeAccess.scopeOf(role, actorUser).require(csp.getStudyProgram().getId());
        return csp;
    }

    /**
     * A ranking must cover every eligible candidature exactly once, with 1..n and no gaps.
     * Anything else is an incomplete decision, and guessing what was meant would be deciding
     * for the совет which candidate they left out.
     */
    private static void requireCompleteRanking(List<Application> eligible, Map<Long, Integer> ranks) {
        if (eligible.isEmpty()) {
            return;
        }
        Set<Long> ids = new java.util.HashSet<>();
        for (Application a : eligible) {
            ids.add(a.getId());
        }
        if (!ranks.keySet().equals(ids)) {
            throw new IllegalArgumentException(
                    "every eligible candidature needs exactly one place: expected " + ids + ", got " + ranks.keySet());
        }
        TreeSet<Integer> places = new TreeSet<>(ranks.values());
        if (places.size() != ids.size() || places.first() != 1 || places.last() != ids.size()) {
            throw new IllegalArgumentException(
                    "places must be 1.." + ids.size() + " with no gaps or ties, got " + ranks.values());
        }
    }

    private AdmissionList newList(CallStudyProgram csp, String type) {
        AdmissionList l = new AdmissionList();
        l.setCallStudyProgram(csp);
        l.setListType(type);
        l.setPublished(false);
        l.setCreatedAt(Instant.now());
        // Flushed by the entry saves that follow; V21 checks readiness on this insert.
        return lists.save(l);
    }

    private AdmissionListEntry entry(AdmissionList list, Application a, Integer rank) {
        AdmissionListEntry e = new AdmissionListEntry();
        e.setAdmissionList(list);
        e.setApplication(a);
        e.setRank(rank);
        return e;
    }

    /** For the screen: the candidate and programme come with it, since the view walks them. */
    private List<Application> byStatusForDisplay(Long cspId, ApplicationStatus status) {
        return applications.findByCallStudyProgramIdAndStatusForDisplay(cspId, status.name());
    }

    private List<Application> byStatus(Long cspId, ApplicationStatus status) {
        return applications.findByCallStudyProgramIdAndStatus(cspId, status.name());
    }

    private Candidate candidate(Application a) {
        List<PriorEducation> studies = priorEducations.findByApplicationId(a.getId());
        BigDecimal total = studies.stream().map(PriorEducation::getEcts)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal lowest = studies.stream().map(PriorEducation::getGpa)
                .min(Comparator.naturalOrder()).orElse(null);
        return new Candidate(a, total, lowest,
                "ELIGIBLE_WITH_EXCEPTION".equals(a.getEligibilityOutcome()));
    }
}
