package mk.ukim.finki.phd.service.impl;

import mk.ukim.finki.phd.model.AppUser;
import mk.ukim.finki.phd.model.Application;
import mk.ukim.finki.phd.model.CallStudyProgram;
import mk.ukim.finki.phd.model.PriorEducation;
import mk.ukim.finki.phd.repository.AppUserRepository;
import mk.ukim.finki.phd.repository.ApplicationRepository;
import mk.ukim.finki.phd.repository.CallStudyProgramRepository;
import mk.ukim.finki.phd.repository.PriorEducationRepository;
import mk.ukim.finki.phd.service.ApplicationTransitionService;
import mk.ukim.finki.phd.service.CandidateApplicationService;
import mk.ukim.finki.phd.service.DuplicateApplicationException;
import mk.ukim.finki.phd.workflow.ActorRole;
import mk.ukim.finki.phd.workflow.ApplicationStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    public CandidateApplicationServiceImpl(ApplicationRepository applications,
                                           PriorEducationRepository priorEducations,
                                           CallStudyProgramRepository callStudyPrograms,
                                           AppUserRepository users,
                                           ApplicationTransitionService transitions) {
        this.applications = applications;
        this.priorEducations = priorEducations;
        this.callStudyPrograms = callStudyPrograms;
        this.users = users;
        this.transitions = transitions;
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
    public void submit(Long applicationId, String username) {
        Application a = requireOwned(applicationId, username);
        requireDraft(a);

        // Set the code and instant on the managed entity but do NOT flush yet: the
        // transition service flushes, so all three columns go out in one UPDATE and
        // satisfy the V1 "submitted shape" constraint together.
        a.setApplicationCode(generateCode(a));
        a.setSubmittedAt(Instant.now());

        transitions.transition(applicationId, ApplicationStatus.SUBMITTED, ActorRole.CANDIDATE, username);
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
