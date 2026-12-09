package mk.ukim.finki.phd.service.admission.impl;

import mk.ukim.finki.phd.model.enumerations.RejectionReason;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.admission.ApplicationDocument;
import mk.ukim.finki.phd.model.common.CallStudyProgramRequiredDocument;
import mk.ukim.finki.phd.model.admission.PriorEducation;
import mk.ukim.finki.phd.repository.admission.ApplicationDocumentRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.common.CallStudyProgramRequiredDocumentRepository;
import mk.ukim.finki.phd.repository.common.DocumentTypeRepository;
import mk.ukim.finki.phd.repository.admission.PriorEducationRepository;
import mk.ukim.finki.phd.service.admission.AdministrativeReviewService;
import mk.ukim.finki.phd.service.common.ApplicationTransitionService;
import mk.ukim.finki.phd.service.common.DocumentStorage;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import mk.ukim.finki.phd.service.common.ProgrammeAccess;
import mk.ukim.finki.phd.service.common.ProgrammeScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AdministrativeReviewServiceImpl implements AdministrativeReviewService {

    private final ApplicationRepository applications;
    private final PriorEducationRepository priorEducations;
    private final ApplicationDocumentRepository documents;
    private final CallStudyProgramRequiredDocumentRepository requiredDocuments;
    private final DocumentTypeRepository documentTypes;
    private final ApplicationTransitionService transitions;
    private final DocumentStorage storage;
    private final ProgrammeAccess programmeAccess;

    public AdministrativeReviewServiceImpl(ApplicationRepository applications,
                                           PriorEducationRepository priorEducations,
                                           ApplicationDocumentRepository documents,
                                           CallStudyProgramRequiredDocumentRepository requiredDocuments,
                                           DocumentTypeRepository documentTypes,
                                           ApplicationTransitionService transitions,
                                           DocumentStorage storage,
                                           ProgrammeAccess programmeAccess) {
        this.programmeAccess = programmeAccess;
        this.applications = applications;
        this.priorEducations = priorEducations;
        this.documents = documents;
        this.requiredDocuments = requiredDocuments;
        this.documentTypes = documentTypes;
        this.transitions = transitions;
        this.storage = storage;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Application> submittedApplications(ActorRole role, String actorUser) {
        ProgrammeScope scope = programmeAccess.scopeOf(role, actorUser);
        return applications.findSubmittedForAdministrativeReview().stream()
                .filter(a -> scope.covers(a.getCallStudyProgram().getStudyProgram().getId()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Application applicationDetail(Long applicationId, ActorRole role, String actorUser) {
        Application application = applications.findByIdForDisplay(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));
        programmeAccess.require(role, actorUser, application);
        return application;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PriorEducation> priorEducation(Long applicationId, ActorRole role, String actorUser) {
        applicationDetail(applicationId, role, actorUser);
        return priorEducations.findByApplicationId(applicationId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DocumentStatus> requiredDocuments(Long applicationId, ActorRole role, String actorUser) {
        Application a = applicationDetail(applicationId, role, actorUser);

        // Keep the row itself, not just its type code: the screen needs the id to link to it
        // and the file name to show what was uploaded. Newest first, so a re-upload wins.
        Map<String, ApplicationDocument> attachedByType = new HashMap<>();
        for (ApplicationDocument d : documents.findByApplicationIdOrderByUploadedAtDesc(applicationId)) {
            attachedByType.putIfAbsent(d.getDocumentTypeCode(), d);
        }
        Set<String> mandatory = requiredDocuments.findByCallStudyProgramId(a.getCallStudyProgram().getId()).stream()
                .filter(rd -> Boolean.TRUE.equals(rd.getMandatory()))
                .map(CallStudyProgramRequiredDocument::getDocumentTypeCode)
                .collect(Collectors.toSet());

        // Every document type, same order as the candidate's own checklist (V14
        // sort_order) — a type the candidate could have used but didn't still shows.
        return documentTypes.findAllByOrderBySortOrderAsc().stream()
                .map(dt -> {
                    ApplicationDocument d = attachedByType.get(dt.getCode());
                    return new DocumentStatus(
                            dt.getCode(),
                            mandatory.contains(dt.getCode()),
                            d != null,
                            d == null ? null : d.getId(),
                            d == null ? null : d.getFileName());
                })
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Download download(Long documentId, ActorRole role, String actorUser) {
        ApplicationDocument doc = documents.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("no document " + documentId));
        // The id is in the URL, so a document is as reachable as its application is.
        programmeAccess.require(role, actorUser, doc.getApplication());
        return new Download(doc.getFileName(), doc.getContentType(), storage.read(doc.getStorageRef()));
    }

    @Override
    @Transactional
    public void passToAcademicReview(Long applicationId, ActorRole role, String actorUser) {
        applicationDetail(applicationId, role, actorUser);
        transitions.transition(applicationId, ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW, role, actorUser);
        transitions.transition(applicationId, ApplicationStatus.UNDER_ACADEMIC_REVIEW, role, actorUser);
    }

    @Override
    @Transactional
    public void rejectIncompleteDocuments(Long applicationId, ActorRole role, String actorUser, String note) {
        if (!StringUtils.hasText(note)) {
            throw new IllegalArgumentException("incomplete-documents rejection requires a note");
        }
        applicationDetail(applicationId, role, actorUser);
        transitions.transition(applicationId, ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW, role, actorUser);
        transitions.transition(applicationId, ApplicationStatus.INELIGIBLE, role, actorUser,
                RejectionReason.INCOMPLETE_DOCUMENTS, note);
    }
}
