package mk.ukim.finki.phd.model.activities;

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
import mk.ukim.finki.phd.model.common.AppUser;
import org.hibernate.Hibernate;

import java.time.Instant;
import java.util.Objects;

/**
 * A seminar round or annual conference: one {@link ActivityDefinition} held in an academic
 * year. Maps {@code activity_event} (V59). The status changes only through
 * {@code ActivityEventTransitionService}; the database guard checks each move.
 */
@Entity
@Table(name = "activity_event")
@Getter
@Setter
@NoArgsConstructor
public class ActivityEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "definition_id", nullable = false)
    private ActivityDefinition definition;

    @Column(nullable = false, length = 9)
    private String academicYear;

    /** An {@code ActivityEventStatus} name. */
    @Column(nullable = false, length = 32)
    private String status = "DRAFT";

    private Instant submissionDeadline;

    private Instant heldOn;

    private String venue;

    /** The школа's претставник (diagram A.1), a DOCTORAL_BOARD account. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "school_representative_id")
    private AppUser schoolRepresentative;

    @Column(nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false, insertable = false)
    private Instant updatedAt;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        ActivityEvent that = (ActivityEvent) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
