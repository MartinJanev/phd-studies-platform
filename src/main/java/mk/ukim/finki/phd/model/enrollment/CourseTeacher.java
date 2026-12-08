package mk.ukim.finki.phd.model.enrollment;

import mk.ukim.finki.phd.model.common.Professor;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.util.Objects;

/**
 * A наставник engaged on a course, with the load share the elaborate records
 * (Табела 7.1, e.g. "Практична криптографија (50% - ИНФ)").
 * Maps {@code course_teacher} (V22, seeded V23); the key is the pair.
 *
 * <p>The shares on a course are not constrained to sum to 100 — several in
 * Табела 7.1 do not (33+33+33 = 99) — so neither the schema nor this class
 * asserts that.
 */
@Entity
@Table(name = "course_teacher")
@IdClass(CourseTeacher.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class CourseTeacher {

    @Id
    @Column(name = "course_id")
    private Long courseId;

    @Id
    @Column(name = "professor_id")
    private Long professorId;

    /** Percentage of the course this teacher carries; {@code null} where unrecorded. */
    @Column(name = "load_pct")
    private Short loadPct;

    /** Read-only view of the course, for listing a teacher's engagements. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id", insertable = false, updatable = false)
    private Course course;

    /** Read-only view of the teacher, for showing a name in the Професор column. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professor_id", insertable = false, updatable = false)
    private Professor professor;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Key implements Serializable {
        private Long courseId;
        private Long professorId;

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            Key that = (Key) o;
            return Objects.equals(courseId, that.courseId)
                    && Objects.equals(professorId, that.professorId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(courseId, professorId);
        }
    }
}
