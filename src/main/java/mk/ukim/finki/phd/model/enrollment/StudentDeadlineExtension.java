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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.Hibernate;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.Objects;

/**
 * An extension of the рок for completing the studies, Art. 76(3). Maps
 * {@code doctoral_student_deadline_extension} (V35). Written once; the 2-year total is the
 * database's to enforce.
 */
@Entity
@Immutable
@Table(name = "doctoral_student_deadline_extension")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StudentDeadlineExtension {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctoral_student_id", nullable = false)
    private DoctoralStudent student;

    @Column(nullable = false)
    private short months;

    @Column(nullable = false)
    private String decisionRef;

    @Column(nullable = false)
    private String grantedBy;

    @Column(nullable = false)
    private Instant grantedAt = Instant.now();

    public StudentDeadlineExtension(DoctoralStudent student, int months, String decisionRef, String grantedBy) {
        this.student = student;
        this.months = (short) months;
        this.decisionRef = decisionRef;
        this.grantedBy = grantedBy;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        StudentDeadlineExtension that = (StudentDeadlineExtension) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
