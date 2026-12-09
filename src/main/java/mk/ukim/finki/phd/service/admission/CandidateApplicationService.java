package mk.ukim.finki.phd.service.admission;

import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.admission.ApplicationDocument;
import mk.ukim.finki.phd.model.admission.PriorEducation;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** The candidate's own application flow (Art. 25). */
public interface CandidateApplicationService {

    List<Application> myApplications(String username);

    /** Load one, ensuring it belongs to this candidate. */
    Application myApplication(Long applicationId, String username);

    /** Start a DRAFT application for a programme within a конкурс. */
    Application createDraft(String username, Long callStudyProgramId, String researchInterest);

    List<PriorEducation> priorEducation(Long applicationId, String username);

    void addPriorEducation(Long applicationId, String username, String kind, String institution,
                           String programName, BigDecimal ects, BigDecimal gpa,
                           boolean taughtInEnglish, LocalDate completedOn);

    /**
     * Change a prior study, while the application is still a draft.
     *
     * <p>These rows are what U1 and U2 are computed from (Art. 21), so once the application
     * has been submitted they are the basis of somebody's decision and stop being the
     * candidate's to edit. {@code requireDraft} is what enforces that — the database does not
     * yet, which is filed as TX.12.
     */
    void updatePriorEducation(Long applicationId, String username, Long priorEducationId,
                              String kind, String institution, String programName,
                              BigDecimal ects, BigDecimal gpa, boolean taughtInEnglish,
                              LocalDate completedOn);

    /** Remove a prior study, while the application is still a draft. */
    void deletePriorEducation(Long applicationId, String username, Long priorEducationId);

    /**
     * Submit the application: assigns the шифра/код and submission instant, then moves
     * DRAFT → SUBMITTED through the guarded transition service. The database enforces the
     * window, the document checklist and code immutability.
     */
    void submit(Long applicationId, String username);

    /**
     * Discard a draft. Only while it is still a DRAFT: once submitted it has a шифра/код
     * and is part of the конкурс, so a candidate may withdraw it but not erase it.
     */
    void deleteDraft(Long applicationId, String username);

    // ---- status history (TX.4) -------------------------------------------

    /**
     * Every status change this application has been through, oldest first. Empty for a
     * draft: the trail records changes, and a draft has not changed yet.
     */
    List<StatusStep> statusHistory(Long applicationId, String username);

    // ---- proposed mentor (spec: "избор/предлог на ментор") ------------------

    /** Mentors accredited for this application's конкурс/programme — the only valid choices. */
    List<mk.ukim.finki.phd.model.common.CallStudyProgramMentor> availableMentors(Long applicationId, String username);

    /** Propose a mentor (or clear the choice with null). Only while the application is a draft. */
    void proposeMentor(Long applicationId, String username, Long mentorId);

    // ---- documents (Art. 25) ----------------------------------------------

    /** Documents attached to this application. */
    List<ApplicationDocument> documents(Long applicationId, String username);

    /**
     * What this конкурс requires, and whether each is attached — the checklist the
     * candidate sees, and the same rule the database enforces at submission.
     */
    List<RequiredDocumentStatus> requiredDocuments(Long applicationId, String username);

    void uploadDocument(Long applicationId, String username, String documentTypeCode, MultipartFile file);

    void deleteDocument(Long documentId, String username);

    /** Open a document for download, checking it belongs to this candidate. */
    Download download(Long documentId, String username);

    /**
     * One step of the timeline, as the candidate may see it: which body acted, never which
     * person. {@code application_status_change} also holds the acting username and a
     * free-text note written by staff for staff; neither is carried here, so a template
     * cannot print them by accident.
     */
    record StatusStep(String fromStatus, String toStatus, String actorRole, String reasonCode,
                      java.time.Instant changedAt) {}

    /** One row of the checklist. */
    record RequiredDocumentStatus(String documentTypeCode, boolean mandatory, boolean attached) {}

    /** A document ready to stream back to the browser. */
    record Download(String fileName, String contentType, java.io.InputStream content) {}
}
