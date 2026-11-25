package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.model.admission.AdmissionList;
import mk.ukim.finki.phd.model.admission.AdmissionListEntry;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.enumerations.ActorRole;

import java.util.List;
import java.util.Optional;

/**
 * Service for final lists (T4.6). Reuses {@link AdmissionList} with {@code listType = 'FINAL'}.
 */
public interface FinalListService {

    /** Get the final list for a study programme, if confirmed. */
    Optional<AdmissionList> getFinalList(Long callStudyProgramId);

    /** Get the entries for a confirmed final list. */
    List<AdmissionListEntry> getFinalListEntries(Long admissionListId);

    /**
     * How many candidatures still have no preliminary outcome, per status — empty when the
     * programme is ready. Drives the board screen's warning so the refusal is visible before
     * the button is pressed rather than after.
     */
    java.util.Map<String, Long> blockingCandidatures(Long callStudyProgramId);

    /** Get preliminary accepted applications for preview before final list is confirmed. */
    List<Application> getPreliminaryAccepted(Long callStudyProgramId);

    /**
     * Confirm the final list (DRAFT): transitions application status of candidates (T10, T15, T16)
     * and creates the AdmissionList and its entries, but does NOT publish it yet.
     */
    AdmissionList confirmFinalList(Long callStudyProgramId, ActorRole role, String actorUser);

    /**
     * Publish the confirmed final list: sets published = true, published_at, published_by.
     * This makes the list immutable.
     */
    AdmissionList publishFinalList(Long callStudyProgramId, String actorUser);
}
