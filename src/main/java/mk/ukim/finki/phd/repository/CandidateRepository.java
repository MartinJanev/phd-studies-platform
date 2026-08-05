package mk.ukim.finki.phd.repository;

import mk.ukim.finki.phd.model.Candidate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CandidateRepository extends JpaRepository<Candidate, Long> {

    Optional<Candidate> findByEmailIgnoreCase(String email);

    Optional<Candidate> findByIdentityDocumentTypeAndIdentityDocumentNumber(String type, String number);
}
