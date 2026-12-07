package mk.ukim.finki.phd.service.enrollment.impl;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.enrollment.StudyContract;
import mk.ukim.finki.phd.model.enrollment.StudyContractSignature;
import mk.ukim.finki.phd.model.enrollment.StudyContractSignatureId;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.enrollment.DoctoralStudentRepository;
import mk.ukim.finki.phd.repository.enrollment.StudyContractRepository;
import mk.ukim.finki.phd.repository.enrollment.StudyContractSignatureRepository;
import mk.ukim.finki.phd.service.common.ApplicationTransitionService;
import mk.ukim.finki.phd.service.common.ProgrammeAccess;
import mk.ukim.finki.phd.service.common.ProgrammeScope;
import mk.ukim.finki.phd.model.exceptions.EnrollmentAlreadyConfirmedException;
import mk.ukim.finki.phd.service.enrollment.EnrollmentService;
import mk.ukim.finki.phd.model.exceptions.EnrollmentWindowClosedException;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.ApplicationStatus;
import mk.ukim.finki.phd.model.enumerations.SignatoryRole;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Implements the app-side of V6; PostgreSQL remains the authority for its invariants. */
@Service
public class EnrollmentServiceImpl implements EnrollmentService {
    private final ApplicationRepository applications;
    private final AppUserRepository users;
    private final StudyContractRepository contracts;
    private final StudyContractSignatureRepository signatures;
    private final DoctoralStudentRepository students;
    private final ApplicationTransitionService transitions;
    private final ProgrammeAccess programmeAccess;

    public EnrollmentServiceImpl(ApplicationRepository applications, AppUserRepository users,
                                 StudyContractRepository contracts,
                                 StudyContractSignatureRepository signatures,
                                 DoctoralStudentRepository students,
                                 ApplicationTransitionService transitions,
                                 ProgrammeAccess programmeAccess) {
        this.applications = applications;
        this.users = users;
        this.contracts = contracts;
        this.signatures = signatures;
        this.students = students;
        this.transitions = transitions;
        this.programmeAccess = programmeAccess;
    }

    @Override
    @Transactional(readOnly = true)
    public List<StudyContract> contractsAwaitingEnrollment(ActorRole role, String actorUser) {
        // Filtered and fetched in one statement. The previous findAll()-then-filter left
        // callStudyProgram lazy, which the staff list screen then walked after the
        // transaction had closed — see EnrollmentServiceTest for the guard.
        ProgrammeScope scope = programmeAccess.scopeOf(role, actorUser);
        return contracts.findForDisplayByApplicationStatus(ApplicationStatus.FINAL_ACCEPTED.name()).stream()
                .filter(c -> scope.covers(c.getApplication().getCallStudyProgram().getStudyProgram().getId()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Application> acceptedApplicationsForCandidate(String username) {
        AppUser user = candidateUser(username);
        return applications.findByCandidateIdForDisplay(user.getCandidate().getId()).stream()
                .filter(a -> "FINAL_ACCEPTED".equals(a.getStatus()) || "ENROLLED".equals(a.getStatus()))
                .toList();
    }

    @Override
    @Transactional
    public StudyContract generateContract(Long applicationId, String candidateUsername, String note) {
        Application application = candidateOwns(applicationId, candidateUsername);
        if (!"FINAL_ACCEPTED".equals(application.getStatus())) {
            throw new IllegalStateException("a contract can only be generated for FINAL_ACCEPTED application");
        }
        return contracts.findByApplicationId(applicationId).orElseGet(() -> {
            StudyContract contract = new StudyContract();
            contract.setApplication(application);
            contract.setContractNumber("DS-" + applicationId + "-" + System.currentTimeMillis());
            contract.setGeneratedAt(Instant.now());
            contract.setNote(StringUtils.hasText(note) ? note.strip() : null);
            return contracts.saveAndFlush(contract);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<StudyContract> contractForDisplay(Long applicationId, ActorRole role, String actorUser) {
        Optional<StudyContract> contract = contracts.findByApplicationIdForDisplay(applicationId);
        contract.ifPresent(c -> programmeAccess.require(role, actorUser, c.getApplication()));
        return contract;
    }

    @Override
    @Transactional(readOnly = true)
    public Set<Long> applicationIdsWithContract(Collection<Long> applicationIds) {
        if (applicationIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(contracts.findApplicationIdsWithContract(applicationIds));
    }

    @Override
    @Transactional(readOnly = true)
    public List<StudyContractSignature> signaturesFor(Long applicationId) {
        return contracts.findByApplicationId(applicationId)
                .map(c -> signatures.findByStudyContractIdOrderBySignedAtAsc(c.getId()))
                .orElse(List.of());
    }

    @Override
    @Transactional
    public void sign(Long applicationId, ActorRole actorRole, String actorUsername) {
        SignatoryRole signatory = SignatoryRole.forActor(actorRole)
                .orElseThrow(() -> new AccessDeniedException("this role cannot sign a study contract"));
        StudyContract contract = contracts.findByApplicationId(applicationId)
                .orElseThrow(() -> new IllegalStateException("generate the study contract before signing"));
        // Art. 32(2): the раководител of THIS programme. V36's scs_programme_scope_tg is the
        // authority; this refuses first, and also covers a signer the database cannot look up.
        programmeAccess.require(actorRole, actorUsername, contract.getApplication());
        if (signatory == SignatoryRole.STUDENT) {
            candidateOwns(applicationId, actorUsername);
        }
        StudyContractSignatureId id = new StudyContractSignatureId(contract.getId(), signatory.name());
        if (signatures.existsById(id)) {
            throw new IllegalStateException("this contract role has already signed");
        }
        StudyContractSignature signature = new StudyContractSignature();
        signature.setId(id);
        signature.setStudyContract(contract);
        signature.setSignedBy(actorUsername);
        signature.setSignedAt(Instant.now());
        signatures.saveAndFlush(signature);
    }

    @Override
    @Transactional
    public void withdrawSignature(Long applicationId, ActorRole actorRole, String actorUsername) {
        // The same mapping that decides which signature you may affix decides which one you
        // may take back — a координатор cannot withdraw the студент's signature.
        SignatoryRole signatory = SignatoryRole.forActor(actorRole)
                .orElseThrow(() -> new AccessDeniedException("this role cannot sign a study contract"));
        StudyContract contract = contracts.findByApplicationId(applicationId)
                .orElseThrow(() -> new IllegalStateException("there is no study contract to unsign"));
        // The signature row is found by role, not by who affixed it, so without this any
        // координатор could take back another programme's HEAD signature. A DELETE carries
        // no actor, so the database cannot check it — this is the only guard.
        programmeAccess.require(actorRole, actorUsername, contract.getApplication());
        if (signatory == SignatoryRole.STUDENT) {
            candidateOwns(applicationId, actorUsername);
        }
        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));
        // Keyed on the досие as well as the status. Since V34 an application cannot leave
        // ENROLLED while it has one, so the two agree through every path the app has; the
        // second test costs nothing and still holds if a row is edited out of band.
        // V18 is the authority for the status case.
        if (ApplicationStatus.ENROLLED.name().equals(application.getStatus())
                || students.findByApplicationId(applicationId).isPresent()) {
            throw new EnrollmentAlreadyConfirmedException();
        }
        StudyContractSignatureId id = new StudyContractSignatureId(contract.getId(), signatory.name());
        if (!signatures.existsById(id)) {
            throw new IllegalStateException("this contract role has not signed");
        }
        signatures.deleteById(id);
        signatures.flush();
    }

    @Override
    @Transactional
    public DoctoralStudent enroll(Long applicationId, String candidateUsername, String matriculationNumber) {
        Application application = candidateOwns(applicationId, candidateUsername);
        if (!StringUtils.hasText(matriculationNumber)) {
            throw new IllegalArgumentException("matriculation number is required");
        }
        // Art. 30 — the рок за запишување is on the конкурс, never in code. V17's
        // application_zenroll_window_tg is the authority; this only turns it into a message.
        Instant deadline = application.getCallStudyProgram().getCall().getEnrollmentDeadline();
        if (deadline != null && Instant.now().isAfter(deadline)) {
            throw new EnrollmentWindowClosedException();
        }
        if (students.findByApplicationId(applicationId).isPresent()) {
            throw new IllegalStateException("a doctoral dossier already exists for this application");
        }
        // CANDIDATE is intentionally explicit: Art. 32/T17 is candidate confirmation.
        transitions.transition(applicationId, ApplicationStatus.ENROLLED, ActorRole.CANDIDATE, candidateUsername);
        Application enrolled = applications.findById(applicationId).orElseThrow();
        DoctoralStudent student = new DoctoralStudent();
        student.setApplication(enrolled);
        student.setMatriculationNumber(matriculationNumber.strip());
        student.setEnrolledAt(Instant.now());
        return students.saveAndFlush(student);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DoctoralStudent> dossierForDisplay(Long applicationId) {
        return students.findByApplicationIdForDisplay(applicationId);
    }

    private AppUser candidateUser(String username) {
        AppUser user = users.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new AccessDeniedException("no such user"));
        if (user.getCandidate() == null) {
            throw new AccessDeniedException("this account is not linked to a candidate");
        }
        return user;
    }

    private Application candidateOwns(Long applicationId, String username) {
        AppUser user = candidateUser(username);
        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));
        if (!user.getCandidate().getId().equals(application.getCandidate().getId())) {
            throw new AccessDeniedException("this application belongs to another candidate");
        }
        return application;
    }
}
