package mk.ukim.finki.phd.repository.admission;

import mk.ukim.finki.phd.model.admission.MentorConsent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MentorConsentRepository extends JpaRepository<MentorConsent, Long> {
    List<MentorConsent> findByApplicationId(Long applicationId);
    Optional<MentorConsent> findByApplicationIdAndStage(Long applicationId, String stage);
}
