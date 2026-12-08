package mk.ukim.finki.phd.repository.enrollment;

import mk.ukim.finki.phd.model.enrollment.Course;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CourseRepository extends JpaRepository<Course, Long> {

    List<Course> findByActiveTrueOrderByNameAsc();

    /** The grouped pickers on the mentor's selection screen are one call each. */
    List<Course> findByCatalogueAndActiveTrueOrderByNameAsc(String catalogue);

    /** Art. 34(1): Етика and Методологија, which every selection must contain. */
    List<Course> findByMandatoryTrueAndActiveTrue();

    /**
     * Courses a candidate may take in the given semester. Semesters III–VI carry
     * activities only, so this returns nothing for them.
     */
    List<Course> findBySemesterMinLessThanEqualAndSemesterMaxGreaterThanEqualAndActiveTrueOrderByNameAsc(
            short semesterA, short semesterB);
}
