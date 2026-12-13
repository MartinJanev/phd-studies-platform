package mk.ukim.finki.phd.repository.activities;

import mk.ukim.finki.phd.model.activities.ActivitySubmissionStatusChange;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ActivitySubmissionStatusChangeRepository extends JpaRepository<ActivitySubmissionStatusChange, Long> {
    List<ActivitySubmissionStatusChange> findBySubmissionIdOrderByChangedAtAscIdAsc(Long submissionId);
}
