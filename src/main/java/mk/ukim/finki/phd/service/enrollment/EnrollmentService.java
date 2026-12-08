package mk.ukim.finki.phd.service.enrollment;

import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.enrollment.StudyContract;
import mk.ukim.finki.phd.model.enrollment.StudyContractSignature;
import mk.ukim.finki.phd.model.enumerations.ActorRole;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The Art. 32 contract and final-enrollment workflow. */
public interface EnrollmentService {

    List<StudyContract> contractsAwaitingEnrollment();

    List<mk.ukim.finki.phd.model.common.Application> acceptedApplicationsForCandidate(String username);

    StudyContract generateContract(Long applicationId, String candidateUsername, String note);

    Optional<StudyContract> contractForDisplay(Long applicationId);

    /** Of these applications, the ones whose договор already exists — drives the list screen's link. */
    Set<Long> applicationIdsWithContract(Collection<Long> applicationIds);

    List<StudyContractSignature> signaturesFor(Long applicationId);

    void sign(Long applicationId, ActorRole actorRole, String actorUsername);

    /**
     * Withdraw the signature this actor's role affixed, while the договор is still
     * preparatory. Refused once the application is ENROLLED (Art. 32(1); V18).
     */
    void withdrawSignature(Long applicationId, ActorRole actorRole, String actorUsername);

    /**
     * The candidate confirms enrollment (Art. 32, T17). The матичен број is assigned by the
     * database (V45); the candidate does not choose it (Art. 89(1), RC.11).
     */
    DoctoralStudent enroll(Long applicationId, String candidateUsername);

    Optional<DoctoralStudent> dossierForDisplay(Long applicationId);
}
