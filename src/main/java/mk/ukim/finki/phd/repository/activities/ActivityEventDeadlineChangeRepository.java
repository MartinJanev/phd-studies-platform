package mk.ukim.finki.phd.repository.activities;

import mk.ukim.finki.phd.model.activities.ActivityEventDeadlineChange;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ActivityEventDeadlineChangeRepository extends JpaRepository<ActivityEventDeadlineChange, Long> {
    List<ActivityEventDeadlineChange> findByEventIdOrderByChangedAtAscIdAsc(Long eventId);
}
