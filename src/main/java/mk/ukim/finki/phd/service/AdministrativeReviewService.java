package mk.ukim.finki.phd.service;

import mk.ukim.finki.phd.model.Application;
import mk.ukim.finki.phd.model.PriorEducation;
import mk.ukim.finki.phd.workflow.ActorRole;

import java.util.List;

/** Administrative-office paperwork gate for submitted applications. */
public interface AdministrativeReviewService {

    /** Applications waiting for the administrative-office paperwork gate, newest first. */
    List<Application> submittedApplications();

    /**
     * One application with the associations the detail screen renders. No ownership check:
     * unlike the candidate's own screens, this is reached only through {@code /review/**},
     * already role-gated to ADMIN_OFFICE/COORDINATOR/SP_COUNCIL in SecurityConfig.
     */
    Application applicationDetail(Long applicationId);

    List<PriorEducation> priorEducation(Long applicationId);

    /**
     * What this конкурс requires, and whether each is attached — the same comparison
     * CandidateApplicationService makes for the candidate's own checklist, kept as a
     * separate copy here because that one is owner-gated to a candidate account and
     * ADMIN_OFFICE is not one.
     */
    List<DocumentStatus> requiredDocuments(Long applicationId);

    /** Documentation is complete: SUBMITTED -> UNDER_ADMINISTRATIVE_REVIEW -> UNDER_ACADEMIC_REVIEW. */
    void passToAcademicReview(Long applicationId, ActorRole role, String actorUser);

    /**
     * Documentation is incomplete: SUBMITTED -> UNDER_ADMINISTRATIVE_REVIEW -> INELIGIBLE,
     * with the structured INCOMPLETE_DOCUMENTS reason required by the database guard.
     */
    void rejectIncompleteDocuments(Long applicationId, ActorRole role, String actorUser, String note);

    /** One row of the document checklist. */
    record DocumentStatus(String documentTypeCode, boolean mandatory, boolean attached) {}
}
