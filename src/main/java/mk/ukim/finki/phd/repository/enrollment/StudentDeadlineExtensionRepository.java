package mk.ukim.finki.phd.repository.enrollment;

import mk.ukim.finki.phd.model.enrollment.StudentDeadlineExtension;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface StudentDeadlineExtensionRepository extends JpaRepository<StudentDeadlineExtension, Long> {

    List<StudentDeadlineExtension> findByStudentIdOrderByGrantedAtAscIdAsc(Long studentId);

    List<StudentDeadlineExtension> findByStudentIdIn(Collection<Long> studentIds);

    boolean existsByStudentId(Long studentId);
}
