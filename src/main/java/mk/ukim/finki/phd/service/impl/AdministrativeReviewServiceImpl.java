package mk.ukim.finki.phd.service.impl;

import mk.ukim.finki.phd.eligibility.RejectionReason;
import mk.ukim.finki.phd.model.Application;
import mk.ukim.finki.phd.model.ApplicationDocument;
import mk.ukim.finki.phd.model.CallStudyProgramRequiredDocument;
import mk.ukim.finki.phd.model.PriorEducation;
import mk.ukim.finki.phd.repository.ApplicationDocumentRepository;
import mk.ukim.finki.phd.repository.ApplicationRepository;
import mk.ukim.finki.phd.repository.CallStudyProgramRequiredDocumentRepository;
import mk.ukim.finki.phd.repository.DocumentTypeRepository;
import mk.ukim.finki.phd.repository.PriorEducationRepository;
import mk.ukim.finki.phd.service.AdministrativeReviewService;
import mk.ukim.finki.phd.service.ApplicationTransitionService;
import mk.ukim.finki.phd.workflow.ActorRole;
import mk.ukim.finki.phd.workflow.ApplicationStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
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

    public AdministrativeReviewServiceImpl(ApplicationRepository applications,
                                           PriorEducationRepository priorEducations,
                                           ApplicationDocumentRepository documents,
                                           CallStudyProgramRequiredDocumentRepository requiredDocuments,
                                           DocumentTypeRepository documentTypes,
                                           ApplicationTransitionService transitions) {
        this.applications = applications;
        this.priorEducations = priorEducations;
        this.documents = documents;
        this.requiredDocuments = requiredDocuments;
        this.documentTypes = documentTypes;
        this.transitions = transitions;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Application> submittedApplications() {
        return applications.findSubmittedForAdministrativeReview();
    }

    @Override
    @Transactional(readOnly = true)
    public Application applicationDetail(Long applicationId) {
        return applications.findByIdForDisplay(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PriorEducation> priorEducation(Long applicationId) {
        return priorEducations.findByApplicationId(applicationId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DocumentStatus> requiredDocuments(Long applicationId) {
        Application a = applicationDetail(applicationId);

        Set<String> attached = documents.findByApplicationIdOrderByUploadedAtDesc(applicationId).stream()
                .map(ApplicationDocument::getDocumentTypeCode)
                .collect(Collectors.toSet());
        Set<String> mandatory = requiredDocuments.findByCallStudyProgramId(a.getCallStudyProgram().getId()).stream()
                .filter(rd -> Boolean.TRUE.equals(rd.getMandatory()))
                .map(CallStudyProgramRequiredDocument::getDocumentTypeCode)
                .collect(Collectors.toSet());

        // Every document type, same order as the candidate's own checklist (V14
        // sort_order) — a type the candidate could have used but didn't still shows.
        return documentTypes.findAllByOrderBySortOrderAsc().stream()
                .map(dt -> new DocumentStatus(
                        dt.getCode(),
                        mandatory.contains(dt.getCode()),
                        attached.contains(dt.getCode())))
                .toList();
    }

    @Override
    @Transactional
    public void passToAcademicReview(Long applicationId, ActorRole role, String actorUser) {
        transitions.transition(applicationId, ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW, role, actorUser);
        transitions.transition(applicationId, ApplicationStatus.UNDER_ACADEMIC_REVIEW, role, actorUser);
    }

    @Override
    @Transactional
    public void rejectIncompleteDocuments(Long applicationId, ActorRole role, String actorUser, String note) {
        if (!StringUtils.hasText(note)) {
            throw new IllegalArgumentException("incomplete-documents rejection requires a note");
        }
        transitions.transition(applicationId, ApplicationStatus.UNDER_ADMINISTRATIVE_REVIEW, role, actorUser);
        transitions.transition(applicationId, ApplicationStatus.INELIGIBLE, role, actorUser,
                RejectionReason.INCOMPLETE_DOCUMENTS, note);
    }
}
