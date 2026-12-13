package mk.ukim.finki.phd.service.activities.impl;

import mk.ukim.finki.phd.model.activities.ActivitySubmission;
import mk.ukim.finki.phd.model.activities.ActivitySubmissionDocument;
import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.activities.ActivitySubmissionDocumentRepository;
import mk.ukim.finki.phd.repository.activities.ActivitySubmissionRepository;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionService;
import mk.ukim.finki.phd.service.common.DocumentStorage;
import mk.ukim.finki.phd.service.common.ProgrammeAccess;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Objects;

@Service
public class ActivitySubmissionServiceImpl implements ActivitySubmissionService {

    private final ActivitySubmissionRepository submissions;
    private final ActivitySubmissionDocumentRepository documents;
    private final AppUserRepository users;
    private final ProgrammeAccess programmeAccess;
    private final DocumentStorage storage;

    public ActivitySubmissionServiceImpl(ActivitySubmissionRepository submissions,
                                         ActivitySubmissionDocumentRepository documents, AppUserRepository users,
                                         ProgrammeAccess programmeAccess, DocumentStorage storage) {
        this.submissions = submissions;
        this.documents = documents;
        this.users = users;
        this.programmeAccess = programmeAccess;
        this.storage = storage;
    }

    @Override
    @Transactional
    public void upload(Long submissionId, String documentType, MultipartFile file, ActorRole role, String actorUser) {
        ActivitySubmission submission = readable(submissionId, role, actorUser);
        if (role != ActorRole.CANDIDATE) {
            throw new AccessDeniedException("only the student uploads their documents");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("activities.error.noFile");
        }
        ActivitySubmissionDocument doc = new ActivitySubmissionDocument();
        doc.setSubmission(submission);
        doc.setDocumentType(documentType);
        doc.setFileName(file.getOriginalFilename() == null ? "document" : file.getOriginalFilename());
        doc.setContentType(file.getContentType());   // V62: FK to allowed_document_format
        doc.setSizeBytes(file.getSize());
        doc.setUploadedBy(actorUser);
        String ref = storage.store(file);
        doc.setStorageRef(ref);
        try {
            documents.saveAndFlush(doc);
        } catch (RuntimeException e) {
            // As CandidateApplicationServiceImpl: a refused row must not leave its bytes behind.
            storage.delete(ref);
            throw e;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<ActivitySubmissionDocument> documents(Long submissionId, ActorRole role, String actorUser) {
        readable(submissionId, role, actorUser);
        return documents.findBySubmissionIdOrderByDocumentTypeAscVersionDesc(submissionId);
    }

    @Override
    @Transactional(readOnly = true)
    public Download download(Long documentId, ActorRole role, String actorUser) {
        ActivitySubmissionDocument doc = documents.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noDocument"));
        readable(doc.getSubmission().getId(), role, actorUser);
        return new Download(doc.getFileName(), doc.getContentType(), storage.read(doc.getStorageRef()));
    }

    /** The submission, if this actor may see it: its student, or an organiser of its programme. */
    ActivitySubmission readable(Long submissionId, ActorRole role, String actorUser) {
        ActivitySubmission s = submissions.findForDisplay(submissionId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noSubmission"));
        if (role == ActorRole.CANDIDATE) {
            Long candidateId = users.findByUsernameIgnoreCase(actorUser)
                    .map(AppUser::getCandidate).map(c -> c.getId()).orElse(null);
            if (!Objects.equals(candidateId, s.getStudent().getApplication().getCandidate().getId())) {
                throw new AccessDeniedException("not this student's submission");
            }
        } else {
            programmeAccess.scopeOf(role, actorUser).require(s.getEvent().getDefinition().getStudyProgram().getId());
        }
        return s;
    }
}
