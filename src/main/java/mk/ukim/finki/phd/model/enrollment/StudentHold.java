package mk.ukim.finki.phd.model.enrollment;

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

import java.time.LocalDate;
import java.util.Objects;

/**
 * One period of мирување (Art. 77–78). Maps {@code doctoral_student_hold} (V35).
 *
 * <p>A period and not a flag, because Art. 77(4) stops the Art. 76 clock for exactly this
 * span. {@code endedOn == null} means the мирување is still running.
 */
@Entity
@Table(name = "doctoral_student_hold")
@Getter
@Setter
@NoArgsConstructor
public class StudentHold {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctoral_student_id", nullable = false)
    private DoctoralStudent student;

    /** A {@code HoldGround} name — Art. 77(2). */
    @Column(nullable = false, length = 32)
    private String ground;

    /** Art. 77(3): the decision of the совет that granted it. */
    @Column(nullable = false)
    private String decisionRef;

    @Column(nullable = false)
    private LocalDate startedOn;

    private LocalDate endedOn;

    /** Until when it was granted, if the decision says so (V75). The 15 days of Art. 78(3) count from it. */
    private LocalDate expectedEndOn;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        StudentHold that = (StudentHold) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
