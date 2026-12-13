package mk.ukim.finki.phd.repository.activities;

import mk.ukim.finki.phd.model.activities.ActivityEventStatusChange;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ActivityEventStatusChangeRepository extends JpaRepository<ActivityEventStatusChange, Long> {
    List<ActivityEventStatusChange> findByEventIdOrderByChangedAtAscIdAsc(Long eventId);
}
