package mk.ukim.finki.phd.service.admission.impl;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.admission.ApplicationDocument;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.CallStudyProgramRequiredDocument;
import mk.ukim.finki.phd.model.admission.PriorEducation;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.admission.ApplicationDocumentRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.common.ApplicationStatusChangeRepository;
import mk.ukim.finki.phd.repository.common.CallStudyProgramRepository;
import mk.ukim.finki.phd.repository.common.CallStudyProgramRequiredDocumentRepository;
import mk.ukim.finki.phd.repository.admission.PriorEducationRepository;
import mk.ukim.finki.phd.service.common.ApplicationTransitionService;
import mk.ukim.finki.phd.service.admission.CandidateApplicationService;
import mk.ukim.finki.phd.service.common.DocumentStorage;
import mk.ukim.finki.phd.model.exceptions.DuplicateApplicationException;
import mk.ukim.finki.phd.model.exceptions.MissingDocumentsException;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Service
public class CandidateApplicationServiceImpl implements CandidateApplicationService {

    /** No I/O/0/1 — an anonymisation code gets read aloud and typed by hand. */
    private static final char[] CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ApplicationRepository applications;
    private final PriorEducationRepository priorEducations;
    private final CallStudyProgramRepository callStudyPrograms;
    private final AppUserRepository users;
    private final ApplicationTransitionService transitions;
    private final ApplicationDocumentRepository documents;
    private final CallStudyProgramRequiredDocumentRepository requiredDocuments;
    private final mk.ukim.finki.phd.repository.common.DocumentTypeRepository documentTypes;
    private final mk.ukim.finki.phd.repository.common.CallStudyProgramMentorRepository accreditedMentors;
    private final DocumentStorage storage;
    private final ApplicationStatusChangeRepository statusChanges;

    public CandidateApplicationServiceImpl(ApplicationRepository applications,
                                           PriorEducationRepository priorEducations,
                                           CallStudyProgramRepository callStudyPrograms,
                                           AppUserRepository users,
                                           ApplicationTransitionService transitions,
                                           ApplicationDocumentRepository documents,
                                           CallStudyProgramRequiredDocumentRepository requiredDocuments,
                                           mk.ukim.finki.phd.repository.common.DocumentTypeRepository documentTypes,
                                           mk.ukim.finki.phd.repository.common.CallStudyProgramMentorRepository accreditedMentors,
                                           DocumentStorage storage,
                                           ApplicationStatusChangeRepository statusChanges) {
        this.applications = applications;
        this.priorEducations = priorEducations;
        this.callStudyPrograms = callStudyPrograms;
        this.users = users;
        this.transitions = transitions;
        this.documents = documents;
        this.requiredDocuments = requiredDocuments;
        this.documentTypes = documentTypes;
        this.accreditedMentors = accreditedMentors;
        this.storage = storage;
        this.statusChanges = statusChanges;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Application> myApplications(String username) {
        return applications.findByCandidateIdForDisplay(requireCandidateUser(username).getCandidate().getId());
    }

    @Override
    @Transactional(readOnly = true)
    public Application myApplication(Long applicationId, String username) {
        requireOwned(applicationId, username);
        // Re-read with the associations the detail template renders (open-in-view is off).
        return applications.findByIdForDisplay(applicationId).orElseThrow();
    }

    @Override
    @Transactional
    public Application createDraft(String username, Long callStudyProgramId, String researchInterest) {
        AppUser user = requireCandidateUser(username);
        CallStudyProgram csp = callStudyPrograms.findById(callStudyProgramId)
                .orElseThrow(() -> new IllegalArgumentException("no programme " + callStudyProgramId));

        // One application per candidate per programme (V1 UNIQUE). Check first so the user
        // gets a message rather than a constraint-violation stack trace.
        boolean already = applications.findByCandidateId(user.getCandidate().getId()).stream()
                .anyMatch(existing -> existing.getCallStudyProgram().getId().equals(callStudyProgramId));
        if (already) {
            throw new DuplicateApplicationException();
        }

        Application a = new Application();
        a.setCandidate(user.getCandidate());
        a.setCallStudyProgram(csp);
        a.setStatus(ApplicationStatus.DRAFT.name());
        a.setResearchInterest(researchInterest);
        // No шифра/код and no submittedAt while DRAFT — the V1 shape constraint enforces it.
        return applications.save(a);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PriorEducation> priorEducation(Long applicationId, String username) {
        requireOwned(applicationId, username);
        return priorEducations.findByApplicationId(applicationId);
    }

    @Override
    @Transactional
    public void addPriorEducation(Long applicationId, String username, String kind, String institution,
                                  String programName, BigDecimal ects, BigDecimal gpa,
                                  boolean taughtInEnglish, LocalDate completedOn) {
        Application a = requireOwned(applicationId, username);
        requireDraft(a);

        PriorEducation pe = new PriorEducation();
        pe.setApplication(a);
        pe.setKind(kind);
        pe.setInstitution(institution);
        pe.setProgramName(programName);
        pe.setEcts(ects);
        pe.setGpa(gpa);
        pe.setTaughtInEnglish(taughtInEnglish);
        pe.setCompletedOn(completedOn);
        // The DB rejects a duplicate cycle, an out-of-range GPA and negative ECTS.
        priorEducations.save(pe);
    }

    @Override
    @Transactional
    public void updatePriorEducation(Long applicationId, String username, Long priorEducationId,
                                     String kind, String institution, String programName,
                                     BigDecimal ects, BigDecimal gpa, boolean taughtInEnglish,
                                     LocalDate completedOn) {
        Application a = requireOwned(applicationId, username);
        requireDraft(a);
        PriorEducation pe = requireOwnPriorEducation(a, priorEducationId);

        pe.setKind(kind);
        pe.setInstitution(institution);
        pe.setProgramName(programName);
        pe.setEcts(ects);
        pe.setGpa(gpa);
        pe.setTaughtInEnglish(taughtInEnglish);
        pe.setCompletedOn(completedOn);
        // Same DB rules as on the way in: one row per cycle, GPA within 5–10, ECTS >= 0.
        priorEducations.save(pe);
    }

    @Override
    @Transactional
    public void deletePriorEducation(Long applicationId, String username, Long priorEducationId) {
        Application a = requireOwned(applicationId, username);
        requireDraft(a);
        priorEducations.delete(requireOwnPriorEducation(a, priorEducationId));
    }

    /**
     * The row must belong to this application. Without it, a candidate could edit somebody
     * else's prior education by guessing an id — requireOwned only proves they own the
     * APPLICATION, not the row they named.
     */
    private PriorEducation requireOwnPriorEducation(Application a, Long priorEducationId) {
        return priorEducations.findById(priorEducationId)
                .filter(pe -> pe.getApplication().getId().equals(a.getId()))
                .orElseThrow(() -> new IllegalArgumentException(
                        "no prior education " + priorEducationId + " on application " + a.getId()));
    }

    @Override
    @Transactional
    public void submit(Long applicationId, String username) {
        Application a = requireOwned(applicationId, username);
        requireDraft(a);

        // Check completeness here so the candidate gets the documents named in their own
        // language. The database enforces the same rule at the UPDATE (V5) and remains the
        // authority — this only makes the refusal legible.
        var attached = documents.findByApplicationIdOrderByUploadedAtDesc(applicationId).stream()
                .map(ApplicationDocument::getDocumentTypeCode)
                .collect(java.util.stream.Collectors.toSet());
        var missing = requiredDocuments.findByCallStudyProgramId(a.getCallStudyProgram().getId()).stream()
                .filter(rd -> Boolean.TRUE.equals(rd.getMandatory()))
                .map(CallStudyProgramRequiredDocument::getDocumentTypeCode)
                .filter(code -> !attached.contains(code))
                .toList();
        if (!missing.isEmpty()) {
            throw new MissingDocumentsException(missing);
        }

        // Set the code and instant on the managed entity but do NOT flush yet: the
        // transition service flushes, so all three columns go out in one UPDATE and
        // satisfy the V1 "submitted shape" constraint together.
        a.setApplicationCode(generateCode(a));
        a.setSubmittedAt(Instant.now());

        transitions.transition(applicationId, ApplicationStatus.SUBMITTED, ActorRole.CANDIDATE, username);
    }

    @Override
    @Transactional
    public void deleteDraft(Long applicationId, String username) {
        Application a = requireOwned(applicationId, username);
        requireDraft(a);

        // Remove the stored files too — the metadata rows go by ON DELETE CASCADE, but
        // the bytes live outside the database and would otherwise be orphaned.
        documents.findByApplicationIdOrderByUploadedAtDesc(applicationId)
                .forEach(d -> storage.delete(d.getStorageRef()));

        applications.delete(a);
    }

    // ---- status history (TX.4) -------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<StatusStep> statusHistory(Long applicationId, String username) {
        requireOwned(applicationId, username);
        return statusChanges.findByApplicationIdOrderByChangedAtAscIdAsc(applicationId).stream()
                .map(c -> new StatusStep(c.getFromStatus(), c.getToStatus(), c.getActorRole(),
                        c.getReasonCode(), c.getChangedAt()))
                .toList();
    }

    // ---- proposed mentor ---------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<mk.ukim.finki.phd.model.common.CallStudyProgramMentor> availableMentors(Long applicationId, String username) {
        Application a = requireOwned(applicationId, username);
        return accreditedMentors.findAccreditedFor(a.getCallStudyProgram().getId());
    }

    @Override
    @Transactional
    public void proposeMentor(Long applicationId, String username, Long mentorId) {
        Application a = requireOwned(applicationId, username);
        requireDraft(a);

        if (mentorId != null) {
            // Only an accredited mentor for THIS конкурс/programme may be proposed. The V3
            // capacity trigger refuses anyone else at acceptance; refusing here means the
            // candidate finds out now rather than months later.
            boolean accredited = accreditedMentors.findAccreditedFor(a.getCallStudyProgram().getId()).stream()
                    .anyMatch(m -> m.getMentorId().equals(mentorId));
            if (!accredited) {
                throw new IllegalArgumentException("that mentor is not accredited for this study programme");
            }
        }
        a.setProposedMentorId(mentorId);
        applications.save(a);
    }

    // ---- documents (Art. 25) ----------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<ApplicationDocument> documents(Long applicationId, String username) {
        requireOwned(applicationId, username);
        return documents.findByApplicationIdOrderByUploadedAtDesc(applicationId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RequiredDocumentStatus> requiredDocuments(Long applicationId, String username) {
        Application a = requireOwned(applicationId, username);
        var attached = documents.findByApplicationIdOrderByUploadedAtDesc(applicationId).stream()
                .map(ApplicationDocument::getDocumentTypeCode)
                .collect(java.util.stream.Collectors.toSet());
        // Which types this конкурс actually demands. Only these carry the asterisk.
        var mandatory = requiredDocuments.findByCallStudyProgramId(a.getCallStudyProgram().getId()).stream()
                .filter(rd -> Boolean.TRUE.equals(rd.getMandatory()))
                .map(CallStudyProgramRequiredDocument::getDocumentTypeCode)
                .collect(java.util.stream.Collectors.toSet());

        // The checklist lists EVERY document type, in the same order as the upload
        // dropdown (document_type.sort_order, V14). Listing only the configured ones made
        // uploads of any other type appear to do nothing: the file arrived but no row
        // changed. Now every type a candidate can pick has a line showing its state.
        return documentTypes.findAllByOrderBySortOrderAsc().stream()
                .map(dt -> new RequiredDocumentStatus(
                        dt.getCode(),
                        mandatory.contains(dt.getCode()),
                        attached.contains(dt.getCode())))
                .toList();
    }

    @Override
    @Transactional
    public void uploadDocument(Long applicationId, String username, String documentTypeCode, MultipartFile file) {
        Application a = requireOwned(applicationId, username);
        requireDraft(a);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("no file was chosen");
        }

        ApplicationDocument doc = new ApplicationDocument();
        doc.setApplication(a);
        doc.setDocumentTypeCode(documentTypeCode);
        doc.setFileName(file.getOriginalFilename() == null ? "document" : file.getOriginalFilename());
        // FK to allowed_document_format: the database refuses a disallowed type, so the
        // "дозволен формат" rule holds even if the form is bypassed.
        doc.setContentType(file.getContentType());
        doc.setSizeBytes(file.getSize());

        String ref = storage.store(file);
        doc.setStorageRef(ref);
        try {
            documents.saveAndFlush(doc);
        } catch (RuntimeException e) {
            // The bytes are written before the row is validated, so a rejected upload —
            // a disallowed format, say — would otherwise leave the file behind. The
            // transaction rolls the row back; this rolls the file back too.
            storage.delete(ref);
            throw e;
        }
    }

    @Override
    @Transactional
    public void deleteDocument(Long documentId, String username) {
        ApplicationDocument doc = documents.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("no document " + documentId));
        Application a = requireOwned(doc.getApplication().getId(), username);
        requireDraft(a);
        String ref = doc.getStorageRef();
        documents.delete(doc);
        storage.delete(ref);
    }

    @Override
    @Transactional(readOnly = true)
    public Download download(Long documentId, String username) {
        ApplicationDocument doc = documents.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("no document " + documentId));
        // Ownership check: a candidate may only download their own documents.
        requireOwned(doc.getApplication().getId(), username);
        return new Download(doc.getFileName(), doc.getContentType(), storage.read(doc.getStorageRef()));
    }

    // ---- helpers ----------------------------------------------------------

    private String generateCode(Application a) {
        String programme = a.getCallStudyProgram().getStudyProgram().getCode();
        String year = a.getCallStudyProgram().getCall().getAcademicYear().substring(0, 4);
        StringBuilder sb = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            sb.append(CODE_ALPHABET[RANDOM.nextInt(CODE_ALPHABET.length)]);
        }
        // Random, not sequential: the published lists are anonymised (Art. 26(3)), so a
        // code must not leak submission order or let one candidate guess another's.
        return "%s-%s-%s".formatted(programme, year, sb);
    }

    private AppUser requireCandidateUser(String username) {
        AppUser user = users.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new AccessDeniedException("no such user"));
        if (user.getCandidate() == null) {
            throw new AccessDeniedException("only a candidate account can act on applications");
        }
        return user;
    }

    /** Ownership check — a candidate may only ever touch their own application. */
    private Application requireOwned(Long applicationId, String username) {
        AppUser user = requireCandidateUser(username);
        Application a = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));
        if (!a.getCandidate().getId().equals(user.getCandidate().getId())) {
            throw new AccessDeniedException("this application belongs to another candidate");
        }
        return a;
    }

    private static void requireDraft(Application a) {
        if (!ApplicationStatus.DRAFT.name().equals(a.getStatus())) {
            throw new IllegalStateException("the application is no longer a draft (" + a.getStatus() + ")");
        }
    }
}
