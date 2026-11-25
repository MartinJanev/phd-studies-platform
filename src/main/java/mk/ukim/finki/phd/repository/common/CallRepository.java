package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.Call;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CallRepository extends JpaRepository<Call, Long> {

    Optional<Call> findByAcademicYear(String academicYear);

    List<Call> findByStatus(String status);
}
