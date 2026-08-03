package mk.ukim.finki.phd.repository;

import mk.ukim.finki.phd.model.PriorEducation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PriorEducationRepository extends JpaRepository<PriorEducation, Long> {

    List<PriorEducation> findByApplicationId(Long applicationId);
}
