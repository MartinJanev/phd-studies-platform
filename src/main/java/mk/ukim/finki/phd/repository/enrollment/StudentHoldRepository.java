package mk.ukim.finki.phd.repository.enrollment;

import mk.ukim.finki.phd.model.enrollment.StudentHold;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface StudentHoldRepository extends JpaRepository<StudentHold, Long> {

    List<StudentHold> findByStudentIdOrderByStartedOnAscIdAsc(Long studentId);

    List<StudentHold> findByStudentIdIn(Collection<Long> studentIds);

    /** The мирување still running, if any — at most one (V35). */
    Optional<StudentHold> findByStudentIdAndEndedOnIsNull(Long studentId);

    boolean existsByStudentId(Long studentId);
}
