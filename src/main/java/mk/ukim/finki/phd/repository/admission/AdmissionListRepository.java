package mk.ukim.finki.phd.repository.admission;

import mk.ukim.finki.phd.model.admission.AdmissionList;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface AdmissionListRepository extends JpaRepository<AdmissionList, Long> {
    Optional<AdmissionList> findByCallStudyProgramIdAndListType(Long callStudyProgramId, String listType);
}
