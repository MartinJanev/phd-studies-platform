package mk.ukim.finki.phd.repository.admission;

import mk.ukim.finki.phd.model.admission.ApplicationConditionResult;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ApplicationConditionResultRepository extends JpaRepository<ApplicationConditionResult, Long> {

    List<ApplicationConditionResult> findByApplicationId(Long applicationId);

    Optional<ApplicationConditionResult> findByApplicationIdAndConditionCode(Long applicationId, String conditionCode);
}
