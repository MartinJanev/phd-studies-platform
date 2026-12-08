package mk.ukim.finki.phd.service.common.impl;

import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.service.common.AdminService;
import mk.ukim.finki.phd.service.common.ApplicationTransitionService;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AdminServiceImpl implements AdminService {

    private final ApplicationRepository applications;
    private final ApplicationTransitionService transitions;
    private final mk.ukim.finki.phd.repository.admission.ApplicationDocumentRepository documents;
    private final mk.ukim.finki.phd.service.common.DocumentStorage storage;

    public AdminServiceImpl(ApplicationRepository applications, ApplicationTransitionService transitions,
                            mk.ukim.finki.phd.repository.admission.ApplicationDocumentRepository documents,
                            mk.ukim.finki.phd.service.common.DocumentStorage storage) {
        this.applications = applications;
        this.transitions = transitions;
        this.documents = documents;
        this.storage = storage;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Application> allApplications() {
        return applications.findAllForDisplay();
    }

    @Override
    @Transactional
    public void editApplication(Long applicationId, String researchInterest) {
        Application a = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));
        a.setResearchInterest(researchInterest);
        applications.save(a);
    }

    @Override
    @Transactional
    public void deleteApplication(Long applicationId) {
        // The stored bytes live outside the database, so ON DELETE CASCADE cannot reach
        // them: without this the files would be orphaned on every admin delete.
        documents.findByApplicationIdOrderByUploadedAtDesc(applicationId)
                .forEach(d -> storage.delete(d.getStorageRef()));

        // prior education, documents, condition results, audit rows and list entries are
        // ON DELETE CASCADE, so the row and its dependents go together.
        applications.deleteById(applicationId);
    }

    /** The statuses the Правилник makes final (Art. 29(3)) or executed (Art. 32). Mirrors V49. */
    private static final java.util.Set<String> FINAL = java.util.Set.of("FINAL_ACCEPTED", "FINAL_REJECTED", "ENROLLED");

    @Override
    @Transactional
    public void forceStatus(Long applicationId, ApplicationStatus toStatus, String actorUser, String note) {
        // A DRAFT has no шифра (V1 shape constraint), and an issued шифра is write-once
        // (Art. 26(3), V1 trigger) — so no application can be forced back to DRAFT.
        // Assumption, not settled law: open-regulatory-questions.md.
        if (toStatus == ApplicationStatus.DRAFT) {
            throw new IllegalArgumentException("an application cannot be forced back to DRAFT: its шифра is write-once (Art. 26(3))");
        }
        Application a = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));

        // Art. 28(3), 29(3): leaving a final decision is a correction of a legal act, and it
        // needs a written reason (RC.21; V49 refuses it too).
        boolean carriesItOut = "FINAL_ACCEPTED".equals(a.getStatus()) && toStatus == ApplicationStatus.ENROLLED;
        if (FINAL.contains(a.getStatus()) && !carriesItOut && (note == null || note.strip().length() < 10)) {
            throw new IllegalArgumentException("admin.error.reasonRequired");
        }

        // V1 requires the "shape" to match the status: anything past DRAFT has a шифра and a
        // submission instant, so a DRAFT forced forward is given both.
        if (a.getApplicationCode() == null) {
            a.setApplicationCode(generateCode(a));
            a.setSubmittedAt(java.time.Instant.now());
        }

        transitions.transition(applicationId, toStatus, ActorRole.SYSTEM_ADMIN, actorUser, null,
                note == null || note.isBlank() ? "administrative override" : note);
    }

    /** Same shape as the candidate service's code: programme, year, random suffix. */
    private static String generateCode(Application a) {
        final char[] alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
        java.security.SecureRandom random = new java.security.SecureRandom();
        StringBuilder sb = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            sb.append(alphabet[random.nextInt(alphabet.length)]);
        }
        return "%s-%s-%s".formatted(
                a.getCallStudyProgram().getStudyProgram().getCode(),
                a.getCallStudyProgram().getCall().getAcademicYear().substring(0, 4),
                sb);
    }
}
