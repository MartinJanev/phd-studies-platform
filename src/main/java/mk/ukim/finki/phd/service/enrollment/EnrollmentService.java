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

    /**
     * The договори still awaiting запишување, for the staff list. A role bound to a study
     * programme (V36 — today the координатор, who signs as раководител) sees only those of
     * its own programmes.
     */
    List<StudyContract> contractsAwaitingEnrollment(ActorRole role, String actorUser);

    List<mk.ukim.finki.phd.model.common.Application> acceptedApplicationsForCandidate(String username);

    StudyContract generateContract(Long applicationId, String candidateUsername, String note);

    /**
     * One договор, for the detail screen. Refused with {@code AccessDeniedException} for an
     * actor bound to other programmes; whether a candidate owns it is the caller's check.
     */
    Optional<StudyContract> contractForDisplay(Long applicationId, ActorRole role, String actorUser);

    /** Of these applications, the ones whose договор already exists — drives the list screen's link. */
    Set<Long> applicationIdsWithContract(Collection<Long> applicationIds);

    List<StudyContractSignature> signaturesFor(Long applicationId);

    /**
     * Affix the Art. 32(2) signature this actor's role stands for. The раководител signs
     * for <em>their</em> programme: an actor bound to other programmes is refused, here and
     * again by the database (V36).
     */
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
