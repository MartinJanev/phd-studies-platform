package mk.ukim.finki.phd.repository.enrollment;

import mk.ukim.finki.phd.model.enrollment.CourseTeacher;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CourseTeacherRepository
        extends JpaRepository<CourseTeacher, CourseTeacher.Key> {

    List<CourseTeacher> findByCourseId(Long courseId);

    List<CourseTeacher> findByProfessorId(Long professorId);

    /** For the Професор column: every teacher of every course in one query. */
    List<CourseTeacher> findByCourseIdIn(List<Long> courseIds);
}
