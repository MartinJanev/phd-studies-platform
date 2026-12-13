package mk.ukim.finki.phd.service.activities.impl;

import mk.ukim.finki.phd.model.activities.ActivitySubmission;
import mk.ukim.finki.phd.model.activities.ActivitySubmissionDocument;
import mk.ukim.finki.phd.model.activities.ActivityEvent;
import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.enumerations.ActivitySubmissionStatus;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.repository.activities.ActivityEventRepository;
import mk.ukim.finki.phd.repository.activities.ActivitySubmissionDocumentRepository;
import mk.ukim.finki.phd.repository.activities.ActivitySubmissionRepository;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionService;
import mk.ukim.finki.phd.service.activities.ActivitySubmissionTransitionService;
import mk.ukim.finki.phd.service.common.DocumentStorage;
import mk.ukim.finki.phd.service.common.ProgrammeAccess;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Service
public class ActivitySubmissionServiceImpl implements ActivitySubmissionService {

    private final ActivitySubmissionRepository submissions;
    private final ActivitySubmissionDocumentRepository documents;
    private final AppUserRepository users;
    private final ProgrammeAccess programmeAccess;
    private final DocumentStorage storage;
    private final ActivityEventRepository events;
    private final ActivitySubmissionTransitionService transitions;

    public ActivitySubmissionServiceImpl(ActivitySubmissionRepository submissions,
                                         ActivitySubmissionDocumentRepository documents, AppUserRepository users,
                                         ProgrammeAccess programmeAccess, DocumentStorage storage,
                                         ActivityEventRepository events, ActivitySubmissionTransitionService transitions) {
        this.events = events;
        this.transitions = transitions;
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

    // ---- A42.2e ------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Intake intake(Long eventId, ActorRole role, String actorUser) {
        ActivityEvent event = events.findForDisplay(eventId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noEvent"));
        programmeAccess.scopeOf(role, actorUser).require(event.getDefinition().getStudyProgram().getId());
        List<Row> rows = submissions.findForIntake(eventId).stream()
                .map(s -> new Row(s, documents.findBySubmissionIdOrderByDocumentTypeAscVersionDesc(s.getId()),
                        submissions.nextStatuses(s.getId(), role.name())))
                .toList();
        return new Intake(event, rows);
    }

    @Override
    @Transactional
    public void returnToStudent(Long submissionId, String reason, ActorRole role, String actorUser) {
        readable(submissionId, role, actorUser);
        if (!StringUtils.hasText(reason)) {
            throw new IllegalArgumentException("activities.error.reasonRequired");
        }
        transitions.transition(submissionId, ActivitySubmissionStatus.RETURNED, role, actorUser, reason.strip());
    }

    @Override
    @Transactional
    public void accept(Long submissionId, ActorRole role, String actorUser) {
        ActivitySubmission s = readable(submissionId, role, actorUser);
        if ("CONFERENCE".equals(s.getEvent().getDefinition().getKind()) && s.getAgendaPosition() == null) {
            Short last = submissions.maxAgendaPosition(s.getEvent().getId());
            s.setAgendaPosition((short) (last == null ? 1 : last + 1));
        }
        transitions.transition(submissionId, ActivitySubmissionStatus.ACCEPTED, role, actorUser, null);
    }

    @Override
    @Transactional
    public void moveOnAgenda(Long submissionId, boolean up, ActorRole role, String actorUser) {
        ActivitySubmission s = readable(submissionId, role, actorUser);
        if (s.getAgendaPosition() == null) {
            throw new IllegalStateException("activities.error.notOnAgenda");
        }
        List<ActivitySubmission> agenda = submissions.findForIntake(s.getEvent().getId()).stream()
                .filter(o -> o.getAgendaPosition() != null)
                .sorted(Comparator.comparing(ActivitySubmission::getAgendaPosition)).toList();
        int i = agenda.indexOf(s);
        int j = up ? i - 1 : i + 1;
        if (j < 0 || j >= agenda.size()) {
            return; // already first or last
        }
        ActivitySubmission other = agenda.get(j);
        Short mine = s.getAgendaPosition();
        s.setAgendaPosition(other.getAgendaPosition());
        other.setAgendaPosition(mine);   // activity_submission_agenda_uq is deferred to commit
        submissions.saveAll(List.of(s, other));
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
