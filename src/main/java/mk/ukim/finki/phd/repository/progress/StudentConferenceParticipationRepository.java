package mk.ukim.finki.phd.repository.progress;

import mk.ukim.finki.phd.model.progress.StudentConferenceParticipation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StudentConferenceParticipationRepository extends JpaRepository<StudentConferenceParticipation, Long> {

    List<StudentConferenceParticipation> findByAnnualReportIdOrderByEventStartAsc(Long annualReportId);

    Optional<StudentConferenceParticipation> findByIdAndAnnualReportId(Long id, Long annualReportId);
}
