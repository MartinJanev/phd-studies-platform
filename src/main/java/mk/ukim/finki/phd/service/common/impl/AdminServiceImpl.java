package mk.ukim.finki.phd.service.common.impl;

import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallCorrection;
import mk.ukim.finki.phd.repository.common.CallCorrectionRepository;
import mk.ukim.finki.phd.repository.common.CallRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.service.common.AdminService;
import mk.ukim.finki.phd.service.common.ApplicationTransitionService;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.repository.enrollment.DoctoralStudentRepository;
import mk.ukim.finki.phd.repository.enrollment.StudentDeadlineExtensionRepository;
import mk.ukim.finki.phd.repository.enrollment.StudentStatusChangeRepository;
import mk.ukim.finki.phd.model.enumerations.StudentStatus;
import mk.ukim.finki.phd.repository.progress.DoctoralAnnualReportRepository;
import java.util.Objects;
import java.util.function.Consumer;

@Service
public class AdminServiceImpl implements AdminService {

    private final ApplicationRepository applications;
    private final ApplicationTransitionService transitions;
    private final mk.ukim.finki.phd.repository.admission.ApplicationDocumentRepository documents;
    private final mk.ukim.finki.phd.service.common.DocumentStorage storage;
    private final CallRepository calls;
    private final CallCorrectionRepository callCorrections;
    private final DoctoralStudentRepository students;
    private final DoctoralAnnualReportRepository annualReports;
    private final StudentStatusChangeRepository statusChanges;
    private final StudentDeadlineExtensionRepository extensions;

    public AdminServiceImpl(ApplicationRepository applications, ApplicationTransitionService transitions,
                            mk.ukim.finki.phd.repository.admission.ApplicationDocumentRepository documents,
                            mk.ukim.finki.phd.service.common.DocumentStorage storage,
                            CallRepository calls, CallCorrectionRepository callCorrections,
                            DoctoralStudentRepository students,
                            DoctoralAnnualReportRepository annualReports,
                            StudentStatusChangeRepository statusChanges,
                            StudentDeadlineExtensionRepository extensions) {
        this.statusChanges = statusChanges;
        this.extensions = extensions;
        this.students = students;
        this.annualReports = annualReports;
        this.applications = applications;
        this.transitions = transitions;
        this.documents = documents;
        this.storage = storage;
        this.calls = calls;
        this.callCorrections = callCorrections;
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
        // A DRAFT has no шифра (V1 shape constraint), and an issued шифра is write-once
        // (Art. 26(3), V1 trigger) — so no application can be forced back to DRAFT.
        // Assumption, not settled law: open-regulatory-questions.md.
        if (toStatus == ApplicationStatus.DRAFT) {
            throw new IllegalArgumentException("an application cannot be forced back to DRAFT: its шифра is write-once (Art. 26(3))");
        }
        Application a = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));

        // V34 refuses this at the database; said here first so the screen can name the way
        // out instead of "a database rule refused it".
        if (ApplicationStatus.ENROLLED.name().equals(a.getStatus()) && toStatus != ApplicationStatus.ENROLLED
                && students.findByApplicationId(applicationId).isPresent()) {
            throw new IllegalStateException("admin.error.enrolledHasDossier");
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

    // ---- запишување (TX.8) -------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Map<Long, String> matriculationNumbers() {
        Map<Long, String> byApplication = new HashMap<>();
        students.findApplicationIdsAndMatriculationNumbers()
                .forEach(row -> byApplication.put((Long) row[0], (String) row[1]));
        return byApplication;
    }

    @Override
    @Transactional
    public void undoEnrollment(Long applicationId, String actorUser, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("admin.undo.error.reason");
        }
        Application a = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));
        DoctoralStudent student = students.findByApplicationId(applicationId).orElse(null);
        if (student == null || !ApplicationStatus.ENROLLED.name().equals(a.getStatus())) {
            throw new IllegalStateException("admin.undo.error.notEnrolled");
        }
        // doctoral_annual_report is ON DELETE CASCADE from the досие (V26): without this the
        // student's reports would be deleted as a side effect.
        if (annualReports.existsByStudentId(student.getId())) {
            throw new IllegalStateException("admin.undo.error.hasReports");
        }

        // A student whose status has since been decided on — мирување, прекин, an extension —
        // was not enrolled by mistake, and those records are not this action's to delete
        // (V35 keeps them with ON DELETE RESTRICT).
        if (!StudentStatus.ENROLLED_DOCTORAL.name().equals(student.getAcademicStatus())
                || statusChanges.existsByStudentId(student.getId())
                || extensions.existsByStudentId(student.getId())) {
            throw new IllegalStateException("admin.undo.error.hasHistory");
        }

        String matriculation = student.getMatriculationNumber();
        // The досие first: V34 refuses the status move while it exists. Flushed so that it is
        // gone before the UPDATE the transition issues, in this same transaction.
        students.delete(student);
        students.flush();

        transitions.transition(applicationId, ApplicationStatus.FINAL_ACCEPTED, ActorRole.SYSTEM_ADMIN,
                actorUser, null,
                "enrollment undone; досие removed (матичен број %s); reason: %s"
                        .formatted(matriculation, reason.strip()));
    }

    // ---- конкурси (TX.6) ---------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<Call> allCalls() {
        return calls.findAll();
    }

    @Override
    @Transactional
    public void correctCall(Long callId, CallText text, String actorUser) {
        Call c = calls.findById(callId)
                .orElseThrow(() -> new IllegalArgumentException("no конкурс " + callId));

        String name = blankToNull(text.name());
        String organizerUnit = blankToNull(text.organizerUnit());
        if (name == null || organizerUnit == null) {
            // Both are NOT NULL, but the database would accept a string of spaces.
            throw new IllegalArgumentException("admin.calls.error.required");
        }
        String nameEn = blankToNull(text.nameEn());

        correct(c, "name", c.getName(), name, c::setName, actorUser);
        correct(c, "nameEn", c.getNameEn(), nameEn == null ? name : nameEn, c::setNameEn, actorUser);
        correct(c, "organizerUnit", c.getOrganizerUnit(), organizerUnit, c::setOrganizerUnit, actorUser);
        correct(c, "selectionCriteria", c.getSelectionCriteria(), blankToNull(text.selectionCriteria()),
                c::setSelectionCriteria, actorUser);
        correct(c, "otherElements", c.getOtherElements(), blankToNull(text.otherElements()),
                c::setOtherElements, actorUser);

        // Flushed here so a refusal — V15 will not let a published конкурс lose its критериуми
        // — is thrown inside this call, and the correction rows roll back with it.
        calls.saveAndFlush(c);
    }

    /** Set one field and record it, but only if it actually changes. */
    private void correct(Call c, String field, String oldValue, String newValue,
                         Consumer<String> setter, String actorUser) {
        if (Objects.equals(oldValue, newValue)) {
            return;
        }
        setter.accept(newValue);
        callCorrections.save(new CallCorrection(c, field, oldValue, newValue, actorUser));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CallCorrection> callCorrections() {
        return callCorrections.findAllForDisplay();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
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
