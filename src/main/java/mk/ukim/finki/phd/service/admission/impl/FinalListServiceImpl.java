package mk.ukim.finki.phd.service.admission.impl;

import mk.ukim.finki.phd.model.admission.AdmissionList;
import mk.ukim.finki.phd.model.admission.AdmissionListEntry;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.repository.admission.AdmissionListEntryRepository;
import mk.ukim.finki.phd.repository.admission.AdmissionListRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.common.CallStudyProgramRepository;
import mk.ukim.finki.phd.service.common.ApplicationTransitionService;
import mk.ukim.finki.phd.model.exceptions.FinalListNotReadyException;
import mk.ukim.finki.phd.service.admission.FinalListService;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class FinalListServiceImpl implements FinalListService {

    /**
     * Statuses that must be resolved before the конечна листа can be established. DRAFT is
     * absent deliberately — an unsubmitted application is not a candidature — and so are the
     * three preliminary outcomes this method itself consumes, plus the terminal ones.
     */
    private static final List<ApplicationStatus> BLOCKING_STATUSES = List.of(
            ApplicationStatus.SUBMITTED,
            ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW,
            ApplicationStatus.UNDER_ACADEMIC_REVIEW,
            ApplicationStatus.ELIGIBLE,
            ApplicationStatus.RANKED,
            ApplicationStatus.APPEAL_SUBMITTED);

    private final AdmissionListRepository admissionListRepository;
    private final AdmissionListEntryRepository admissionListEntryRepository;
    private final CallStudyProgramRepository callStudyProgramRepository;
    private final ApplicationRepository applicationRepository;
    private final ApplicationTransitionService transitionService;

    public FinalListServiceImpl(AdmissionListRepository admissionListRepository,
                                AdmissionListEntryRepository admissionListEntryRepository,
                                CallStudyProgramRepository callStudyProgramRepository,
                                ApplicationRepository applicationRepository,
                                ApplicationTransitionService transitionService) {
        this.admissionListRepository = admissionListRepository;
        this.admissionListEntryRepository = admissionListEntryRepository;
        this.callStudyProgramRepository = callStudyProgramRepository;
        this.applicationRepository = applicationRepository;
        this.transitionService = transitionService;
    }

    @Override
    public Optional<AdmissionList> getFinalList(Long callStudyProgramId) {
        return admissionListRepository.findByCallStudyProgramIdAndListType(callStudyProgramId, "FINAL");
    }

    @Override
    public List<AdmissionListEntry> getFinalListEntries(Long admissionListId) {
        return admissionListEntryRepository.findByAdmissionListIdForDisplay(admissionListId);
    }

    @Override
    public Map<String, Long> blockingCandidatures(Long callStudyProgramId) {
        Map<String, Long> blocking = new LinkedHashMap<>();
        for (ApplicationStatus status : BLOCKING_STATUSES) {
            long count = applicationRepository
                    .findByCallStudyProgramIdAndStatus(callStudyProgramId, status.name()).size();
            if (count > 0) {
                blocking.put(status.name(), count);
            }
        }
        return blocking;
    }

    @Override
    public List<Application> getPreliminaryAccepted(Long callStudyProgramId) {
        return applicationRepository.findByCallStudyProgramIdAndStatus(callStudyProgramId, ApplicationStatus.PRELIMINARY_ACCEPTED.name());
    }

    @Override
    @Transactional
    public AdmissionList confirmFinalList(Long callStudyProgramId, ActorRole role, String actorUser) {
        // No role check here on purpose. allowed_transition (V2) already restricts every
        // FINAL_* edge to DOCTORAL_BOARD and the trigger enforces it, so a second check in
        // Java could only ever disagree with the database — and this one did: it rejected
        // SYSTEM_ADMIN, whom V10 grants every transition and whom SecurityConfig lets into
        // /board/**. Take the role from CurrentUser and let the database
        // be the authority.

        CallStudyProgram csp = callStudyProgramRepository.findById(callStudyProgramId)
                .orElseThrow(() -> new IllegalArgumentException("Invalid CallStudyProgram ID: " + callStudyProgramId));

        Optional<AdmissionList> existing = admissionListRepository.findByCallStudyProgramIdAndListType(callStudyProgramId, "FINAL");
        if (existing.isPresent()) {
            throw new IllegalStateException("Final list is already confirmed.");
        }

        // Art. 28 -> 29: every приговор is decided before the конечна листа is established,
        // and V1's call_deadline_order_ck already puts appeal_deadline before final_list_date.
        // Anything not yet at a preliminary outcome would otherwise be dropped from the list
        // in silence — and permanently, because this method refuses to run a second time.
        // V19 is the authority; this makes the refusal legible and names what is blocking.
        Map<String, Long> blocking = blockingCandidatures(callStudyProgramId);
        if (!blocking.isEmpty()) {
            throw new FinalListNotReadyException(blocking);
        }

        // 1. Create Final AdmissionList as draft (published = false)
        AdmissionList list = new AdmissionList();
        list.setCallStudyProgram(csp);
        list.setListType("FINAL");
        list.setPublished(false);
        list.setCreatedAt(Instant.now());
        list = admissionListRepository.save(list);

        // 2. Fetch candidates in all source statuses
        List<Application> prelimAccepted = applicationRepository.findByCallStudyProgramIdAndStatus(callStudyProgramId, ApplicationStatus.PRELIMINARY_ACCEPTED.name());
        List<Application> prelimRejected = applicationRepository.findByCallStudyProgramIdAndStatus(callStudyProgramId, ApplicationStatus.PRELIMINARY_REJECTED.name());
        List<Application> ineligible = applicationRepository.findByCallStudyProgramIdAndStatus(callStudyProgramId, ApplicationStatus.INELIGIBLE.name());

        // Sort accepted candidates to rank them. We preserve any ranks established in the preliminary list,
        // otherwise fall back to code-based ordering.
        // Both прелиминарни листи (TX.15): the совет ranks once, places 1..slots on the admitted
        // list and the rest on Art. 26(2)'s посебна листа, so a candidate admitted on appeal from
        // below the places inherits their place from the second list. The ineligible were never
        // ranked, so their rank stays NULL.
        List<AdmissionListEntry> prelimEntries = new ArrayList<>();
        for (String type : List.of("PRELIMINARY_ADMITTED", "PRELIMINARY_REJECTED")) {
            admissionListRepository.findByCallStudyProgramIdAndListType(callStudyProgramId, type)
                    .ifPresent(l -> prelimEntries.addAll(admissionListEntryRepository.findByAdmissionListId(l.getId())));
        }

        List<Application> sortedAccepted = new ArrayList<>(prelimAccepted);
        sortedAccepted.sort((a, b) -> {
            Integer rankA = getRankFromEntries(prelimEntries, a.getId());
            Integer rankB = getRankFromEntries(prelimEntries, b.getId());
            if (rankA != null && rankB != null) {
                return rankA.compareTo(rankB);
            } else if (rankA != null) {
                return -1;
            } else if (rankB != null) {
                return 1;
            }
            String codeA = a.getApplicationCode() != null ? a.getApplicationCode() : "";
            String codeB = b.getApplicationCode() != null ? b.getApplicationCode() : "";
            return codeA.compareTo(codeB);
        });

        // 3. Process accepted: transition to FINAL_ACCEPTED and record list entries.
        // The rank is INHERITED from the прелиминарна листа, never invented here. Until
        // Slice 3 builds that list there is nothing to inherit, and rank stays NULL —
        // which V7 allows (ale_rank_ck: "rank IS NULL OR rank > 0"). Numbering by
        // applicationCode instead would publish an order that looks like merit and is
        // really arrival order.
        for (Application app : sortedAccepted) {
            transitionService.transition(app.getId(), ApplicationStatus.FINAL_ACCEPTED, role, actorUser);

            AdmissionListEntry entry = new AdmissionListEntry();
            entry.setAdmissionList(list);
            entry.setApplication(app);
            entry.setRank(getRankFromEntries(prelimEntries, app.getId()));
            admissionListEntryRepository.save(entry);
        }

        // 4. Process rejected: transition to FINAL_REJECTED (no entries required)
        for (Application app : prelimRejected) {
            transitionService.transition(app.getId(), ApplicationStatus.FINAL_REJECTED, role, actorUser);
        }
        for (Application app : ineligible) {
            transitionService.transition(app.getId(), ApplicationStatus.FINAL_REJECTED, role, actorUser);
        }

        return list;
    }

    private Integer getRankFromEntries(List<AdmissionListEntry> entries, Long applicationId) {
        return entries.stream()
                .filter(e -> e.getApplication().getId().equals(applicationId))
                .map(AdmissionListEntry::getRank)
                .findFirst()
                .orElse(null);
    }

    @Override
    @Transactional
    public AdmissionList publishFinalList(Long callStudyProgramId, String actorUser) {
        AdmissionList list = admissionListRepository.findByCallStudyProgramIdAndListType(callStudyProgramId, "FINAL")
                .orElseThrow(() -> new IllegalArgumentException("No final list confirmed for CallStudyProgram ID: " + callStudyProgramId));

        if (list.isPublished()) {
            throw new IllegalStateException("Final list is already published.");
        }

        list.setPublished(true);
        list.setPublishedAt(Instant.now());
        list.setPublishedBy(actorUser);

        return admissionListRepository.save(list);
    }
}
