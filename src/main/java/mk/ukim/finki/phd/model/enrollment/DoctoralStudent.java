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
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Instant;
import java.util.Objects;

/**
 * Студентско досие (spec "Финално запишување"). Maps {@code doctoral_student} (V6).
 *
 * <p>Opened only for an {@code ENROLLED} application (trigger). Programme, mentor and
 * конкурс are reached through the application — see the {@code doctoral_student_full} view.
 */
@Entity
@DynamicUpdate
@Table(name = "doctoral_student")
@Getter
@Setter
@NoArgsConstructor
public class DoctoralStudent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false, unique = true)
    private Application application;

    /**
     * Матичен број — globally unique. Assigned by the database when the досие is inserted
     * (V45, Art. 89(1): the служба keeps the матична книга); never chosen by the student.
     */
    @Generated(event = EventType.INSERT)
    @Column(insertable = false, nullable = false, length = 32, unique = true)
    private String matriculationNumber;

    @Column(nullable = false, length = 32)
    private String academicStatus = "ENROLLED_DOCTORAL";

    /** I to VI. Starts at I; staff record every later one (V71). Null only where the status ended before V76. */
    private Short currentSemester = 1;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(insertable = false, updatable = false)
    private Short currentStudyYear;

    /** A {@code StudentEndReason} name; set exactly when the status is {@code ENDED} (V35). */
    @Column(length = 32)
    private String endedReason;

    @Column(nullable = false)
    private Instant enrolledAt = Instant.now();

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        DoctoralStudent that = (DoctoralStudent) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
