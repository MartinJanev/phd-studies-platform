package mk.ukim.finki.phd.service;

import mk.ukim.finki.phd.model.DoctoralStudent;
import mk.ukim.finki.phd.model.StudyContract;
import mk.ukim.finki.phd.model.StudyContractSignature;
import mk.ukim.finki.phd.workflow.ActorRole;

import java.util.List;
import java.util.Optional;

/** The Art. 32 contract and final-enrollment workflow. */
public interface EnrollmentService {

    List<StudyContract> contractsAwaitingEnrollment();

    List<mk.ukim.finki.phd.model.Application> acceptedApplicationsForCandidate(String username);

    StudyContract generateContract(Long applicationId, String candidateUsername, String note);

    Optional<StudyContract> contractForDisplay(Long applicationId);

    List<StudyContractSignature> signaturesFor(Long applicationId);

    void sign(Long applicationId, ActorRole actorRole, String actorUsername);

    DoctoralStudent enroll(Long applicationId, String candidateUsername, String matriculationNumber);

    Optional<DoctoralStudent> dossierForDisplay(Long applicationId);
}
