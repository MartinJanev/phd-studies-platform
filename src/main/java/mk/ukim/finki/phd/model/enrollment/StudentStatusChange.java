package mk.ukim.finki.phd.model.enrollment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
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
 * One step of a doctoral student's status history. Maps
 * {@code doctoral_student_status_change} (V35).
 *
 * <p>Read-only on purpose, like {@code ApplicationStatusChange}: the only writer is the
 * database's {@code enforce_student_status_change} trigger.
 */
@Entity
@Immutable
@Table(name = "doctoral_student_status_change")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StudentStatusChange {

    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctoral_student_id", nullable = false)
    private DoctoralStudent student;

    @Column(nullable = false, length = 32)
    private String fromStatus;

    @Column(nullable = false, length = 32)
    private String toStatus;

    @Column(length = 32)
    private String endedReason;

    @Column(nullable = false, length = 32)
    private String actorRole;

    @Column(nullable = false)
    private String actorUser;

    @Column(columnDefinition = "text")
    private String note;

    @Column(nullable = false)
    private Instant changedAt;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        StudentStatusChange that = (StudentStatusChange) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
