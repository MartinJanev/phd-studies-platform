package mk.ukim.finki.phd.service.impl;

import mk.ukim.finki.phd.model.Application;
import mk.ukim.finki.phd.repository.ApplicationRepository;
import mk.ukim.finki.phd.service.AdminService;
import mk.ukim.finki.phd.service.ApplicationTransitionService;
import mk.ukim.finki.phd.workflow.ActorRole;
import mk.ukim.finki.phd.workflow.ApplicationStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AdminServiceImpl implements AdminService {

    private final ApplicationRepository applications;
    private final ApplicationTransitionService transitions;
    private final mk.ukim.finki.phd.repository.ApplicationDocumentRepository documents;
    private final mk.ukim.finki.phd.service.DocumentStorage storage;

    public AdminServiceImpl(ApplicationRepository applications, ApplicationTransitionService transitions,
                            mk.ukim.finki.phd.repository.ApplicationDocumentRepository documents,
                            mk.ukim.finki.phd.service.DocumentStorage storage) {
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

    @Override
    @Transactional
    public void forceStatus(Long applicationId, ApplicationStatus toStatus, String actorUser, String note) {
        Application a = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));

        // V1 requires the "shape" to match the status: a DRAFT has no шифра and no
        // submission instant, anything else must have both. The transition guard would
        // otherwise let the move through and the shape constraint would reject it — so
        // bring the columns along with the status. This satisfies the constraint rather
        // than avoiding it: the row stays legal either way.
        if (toStatus == ApplicationStatus.DRAFT) {
            a.setApplicationCode(null);
            a.setSubmittedAt(null);
        } else if (a.getApplicationCode() == null) {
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
