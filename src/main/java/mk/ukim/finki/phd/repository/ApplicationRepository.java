package mk.ukim.finki.phd.repository;

import mk.ukim.finki.phd.model.Application;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ApplicationRepository extends JpaRepository<Application, Long> {

    Optional<Application> findByApplicationCode(String applicationCode);

    List<Application> findByCandidateId(Long candidateId);

    List<Application> findByCallStudyProgramIdAndStatus(Long callStudyProgramId, String status);
}
