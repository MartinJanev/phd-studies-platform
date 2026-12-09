package mk.ukim.finki.phd.repository.enrollment;

import mk.ukim.finki.phd.model.enrollment.StudentStatusChange;
import org.springframework.data.repository.Repository;

import java.util.List;

/** Read-only: the rows are written by the database (V35), never by Java. */
public interface StudentStatusChangeRepository extends Repository<StudentStatusChange, Long> {

    List<StudentStatusChange> findByStudentIdOrderByChangedAtAscIdAsc(Long studentId);

    boolean existsByStudentId(Long studentId);
}
