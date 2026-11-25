package mk.ukim.finki.phd.service.admission.impl;

import mk.ukim.finki.phd.model.enumerations.RejectionReason;
import mk.ukim.finki.phd.model.admission.Appeal;
import mk.ukim.finki.phd.model.admission.AppealDocument;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.repository.admission.AppealDocumentRepository;
import mk.ukim.finki.phd.repository.admission.AppealRepository;
import mk.ukim.finki.phd.model.exceptions.AppealAlreadyDecidedException;
import mk.ukim.finki.phd.model.exceptions.AppealAlreadyFiledException;
import mk.ukim.finki.phd.service.admission.AppealService;
import mk.ukim.finki.phd.model.exceptions.AppealWindowClosedException;
import mk.ukim.finki.phd.service.common.ApplicationTransitionService;
import mk.ukim.finki.phd.service.admission.CandidateApplicationService;
import mk.ukim.finki.phd.service.common.DocumentStorage;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class AppealServiceImpl implements AppealService {

    private final AppealRepository appeals;
    private final AppealDocumentRepository documents;
    private final CandidateApplicationService candidateApplications;
    private final ApplicationTransitionService transitions;
    private final DocumentStorage storage;

    public AppealServiceImpl(AppealRepository appeals,
                             AppealDocumentRepository documents,
                             CandidateApplicationService candidateApplications,
                             ApplicationTransitionService transitions,
                             DocumentStorage storage) {
        this.appeals = appeals;
        this.documents = documents;
        this.candidateApplications = candidateApplications;
        this.transitions = transitions;
        this.storage = storage;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Appeal> myAppeal(Long applicationId, String username) {
        return ownedAppeal(applicationId, username);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AppealDocument> evidence(Long applicationId, String username) {
        return ownedAppeal(applicationId, username)
                .map(appeal -> documents.findByAppealIdOrderByUploadedAtDesc(appeal.getId()))
                .orElseGet(List::of);
    }

    @Override
    @Transactional
    public Appeal file(Long applicationId, String username, String appealTypeCode,
                       String rationale, MultipartFile evidence) {
        Application application = candidateApplications.myApplication(applicationId, username);

        if (!StringUtils.hasText(rationale)) {
            // Art. 28(2): приговорот се поднесува во писмена форма. NOT NULL alone would
            // accept an empty string.
            throw new IllegalArgumentException("образложение is required");
        }
        if (appeals.findByApplicationId(applicationId).isPresent()) {
            // Not redundant with the transition guard: V2 returns early when the new status
            // equals the old one, so re-filing would move APPEAL_SUBMITTED to
            // APPEAL_SUBMITTED as a silent no-op and then record APPEAL_SUBMITTED as the
            // contested outcome. appeal_application_uq is the authority; this is the message.
            throw new AppealAlreadyFiledException();
        }
        requireWindowOpen(application);

        // The contested outcome, read BEFORE the transition overwrites it.
        String contested = application.getStatus();

        // Filing is the act of appealing, so the status moves first: V8 refuses an appeal
        // row unless the application is already APPEAL_SUBMITTED. CANDIDATE is hardcoded
        // here as one of the two sanctioned cases — a candidate acting on their own
        // application. Whether the outcome is appealable at all is V2's decision, not ours.
        transitions.transition(applicationId, ApplicationStatus.APPEAL_SUBMITTED,
                ActorRole.CANDIDATE, username);

        Appeal appeal = new Appeal();
        appeal.setApplication(application);
        appeal.setAppealTypeCode(appealTypeCode);
        appeal.setPreliminaryStatus(contested);
        appeal.setRationale(rationale.strip());
        // Flush now so the V16 window guard and V8's status guard answer here, inside this
        // transaction, and take the status change down with them if they refuse.
        appeal = appeals.saveAndFlush(appeal);

        if (evidence != null && !evidence.isEmpty()) {
            store(appeal, evidence);
        }
        return appeal;
    }

    @Override
    @Transactional
    public void attachEvidence(Long applicationId, String username, MultipartFile file) {
        Appeal appeal = ownedAppeal(applicationId, username)
                .orElseThrow(() -> new IllegalStateException("no приговор has been filed"));
        if (appeal.getDecision() != null) {
            // Art. 28(3): the ruling is конечна, so there is nothing left to support.
            throw new AppealAlreadyDecidedException();
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("no file was chosen");
        }
        store(appeal, file);
    }

    @Override
    @Transactional(readOnly = true)
    public CandidateApplicationService.Download download(Long appealDocumentId, String username) {
        AppealDocument doc = documents.findById(appealDocumentId)
                .orElseThrow(() -> new IllegalArgumentException("no appeal document " + appealDocumentId));
        // Ownership, reached through the приговор's application.
        candidateApplications.myApplication(doc.getAppeal().getApplication().getId(), username);
        return read(doc);
    }

    // ---- the совет's side (Art. 28(2)-(3)) ---------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<Appeal> awaitingDecision() {
        return appeals.findAwaitingDecision();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Long> evidenceCounts() {
        return documents.countPerAppeal().stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> (Long) row[1]));
    }

    @Override
    @Transactional(readOnly = true)
    public Appeal forDecision(Long appealId) {
        return appeals.findByIdForDisplay(appealId)
                .orElseThrow(() -> new IllegalArgumentException("no appeal " + appealId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<AppealDocument> evidenceFor(Long appealId) {
        return documents.findByAppealIdOrderByUploadedAtDesc(appealId);
    }

    @Override
    @Transactional(readOnly = true)
    public CandidateApplicationService.Download downloadAsCouncil(Long appealDocumentId) {
        // No ownership check: the совет rules on приговори it does not own. The URL is
        // gated to SP_COUNCIL in SecurityConfig.
        return read(documents.findById(appealDocumentId)
                .orElseThrow(() -> new IllegalArgumentException("no appeal document " + appealDocumentId)));
    }

    @Override
    @Transactional
    public void decide(Long appealId, String decision, String decisionRationale,
                       ActorRole role, String actorUser) {
        Appeal appeal = appeals.findById(appealId)
                .orElseThrow(() -> new IllegalArgumentException("no appeal " + appealId));

        if (appeal.getDecision() != null) {
            // The V8 trigger refuses the overwrite anyway; this is the legible form.
            throw new AppealAlreadyDecidedException();
        }
        if (!StringUtils.hasText(decisionRationale)) {
            // The ruling is a legal act and it is final — it does not go unexplained.
            throw new IllegalArgumentException("a decision rationale is required");
        }

        ApplicationStatus target = switch (decision) {
            case "ACCEPTED" -> ApplicationStatus.PRELIMINARY_ACCEPTED;
            case "REJECTED" -> ApplicationStatus.PRELIMINARY_REJECTED;
            default -> throw new IllegalArgumentException("unsupported appeal decision: " + decision);
        };

        // All three together, or appeal_decision_shape_ck refuses the row.
        appeal.setDecision(decision);
        appeal.setDecisionRationale(decisionRationale.strip());
        appeal.setDecidedBy(actorUser);
        appeal.setDecidedAt(Instant.now());
        appeals.saveAndFlush(appeal);

        // D2: the outcome routes back through PRELIMINARY_*, so the Стручен совет still
        // authors every FINAL_* (Art. 29(2)). T14 requires a structured reason; T13 does not.
        transitions.transition(appeal.getApplication().getId(), target, role, actorUser,
                target == ApplicationStatus.PRELIMINARY_REJECTED ? RejectionReason.APPEAL_DISMISSED : null,
                decisionRationale.strip());
    }

    // ---- helpers ----------------------------------------------------------

    /**
     * Reuses the candidate service's ownership check rather than repeating it, and stays
     * private: a public method calling a sibling would bypass the proxy and lose the
     * transaction.
     */
    private Optional<Appeal> ownedAppeal(Long applicationId, String username) {
        candidateApplications.myApplication(applicationId, username);
        return appeals.findByApplicationId(applicationId);
    }

    /**
     * Spec §Приговори: "во рок утврден со конкурсот". V16 enforces this in the database and
     * remains the authority; checking here only makes the refusal legible.
     */
    private void requireWindowOpen(Application application) {
        Instant deadline = application.getCallStudyProgram().getCall().getAppealDeadline();
        if (Instant.now().isAfter(deadline)) {
            throw new AppealWindowClosedException();
        }
    }

    private CandidateApplicationService.Download read(AppealDocument doc) {
        return new CandidateApplicationService.Download(
                doc.getFileName(), doc.getContentType(), storage.read(doc.getStorageRef()));
    }

    private void store(Appeal appeal, MultipartFile file) {
        AppealDocument doc = new AppealDocument();
        doc.setAppeal(appeal);
        doc.setFileName(file.getOriginalFilename() == null ? "document" : file.getOriginalFilename());
        // FK to allowed_document_format: a disallowed format is refused by the database.
        doc.setContentType(file.getContentType());

        String ref = storage.store(file);
        doc.setStorageRef(ref);
        try {
            documents.saveAndFlush(doc);
        } catch (RuntimeException e) {
            // The bytes are written before the row is validated, so a rejected upload would
            // otherwise leave the file behind.
            storage.delete(ref);
            throw e;
        }
    }
}
