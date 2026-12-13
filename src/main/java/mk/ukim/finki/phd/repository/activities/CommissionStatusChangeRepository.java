package mk.ukim.finki.phd.repository.activities;

import mk.ukim.finki.phd.model.activities.CommissionStatusChange;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CommissionStatusChangeRepository extends JpaRepository<CommissionStatusChange, Long> {

    List<CommissionStatusChange> findByCommissionIdOrderByChangedAtAscIdAsc(Long commissionId);
}
