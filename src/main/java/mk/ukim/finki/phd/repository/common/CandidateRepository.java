package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.Candidate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CandidateRepository extends JpaRepository<Candidate, Long> {

    Optional<Candidate> findByEmailIgnoreCase(String email);

    Optional<Candidate> findByIdentityDocumentTypeAndIdentityDocumentNumber(String type, String number);
}
