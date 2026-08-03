package mk.ukim.finki.phd.repository;

import mk.ukim.finki.phd.model.Call;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CallRepository extends JpaRepository<Call, Long> {

    Optional<Call> findByAcademicYear(String academicYear);

    List<Call> findByStatus(String status);
}
