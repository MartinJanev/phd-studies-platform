package mk.ukim.finki.phd.model.enrollment;

import mk.ukim.finki.phd.model.common.Application;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.Hibernate;

import java.time.Instant;
import java.util.Objects;

/**
 * A subject enrolled for one candidate in one semester, and the mentor's
 * signature on it. Maps {@code student_course_enrolment} (V24).
 *
 * <p>Keyed on {@link Application}, not {@code DoctoralStudent}: the mentor may act
 * from {@code FINAL_ACCEPTED}, and a doctoral-student row only exists once the
 * candidate is {@code ENROLLED}.
 *
 * <p>The signature is the mentor's legal act, so the database freezes a signed row
 * — course, semester and year cannot move, and it cannot be deleted, until the
 * signature is withdrawn (V24 triggers).
 */
@Entity
@Table(name = "student_course_enrolment")
@Getter
@Setter
@NoArgsConstructor
public class StudentCourseEnrolment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    /** 1 or 2 — only those two semesters carry courses (Табела 6.1). */
    @Column(nullable = false)
    private Short semester;

    @Column(name = "academic_year", nullable = false, length = 9)
    private String academicYear;

    @Column(name = "selected_by", nullable = false, length = 255)
    private String selectedBy;

    @Column(name = "selected_at", nullable = false)
    private Instant selectedAt = Instant.now();

    /** Потпис — null until the mentor signs. Moves together with {@link #signedAt}. */
    @Column(name = "signed_by", length = 255)
    private String signedBy;

    @Column(name = "signed_at")
    private Instant signedAt;

    public boolean isSigned() {
        return signedAt != null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        StudentCourseEnrolment that = (StudentCourseEnrolment) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
