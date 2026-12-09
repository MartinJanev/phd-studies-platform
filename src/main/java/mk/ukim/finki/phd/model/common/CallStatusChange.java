package mk.ukim.finki.phd.model.common;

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
 * One step of a конкурс's lifecycle, forward or back. Maps {@code call_status_change} (V51).
 *
 * <p>Read-only from Java: the rows are written by {@code call_status_change_tg} whenever
 * {@code call.status} changes, so no writer can skip them. A step back carries a reason.
 */
@Entity
@Immutable
@Table(name = "call_status_change")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CallStatusChange {

    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "call_id", nullable = false)
    private Call call;

    @Column(nullable = false, length = 16)
    private String fromStatus;

    @Column(nullable = false, length = 16)
    private String toStatus;

    /** The account, or the database session user for a step taken in plain SQL. */
    @Column(nullable = false)
    private String actorUser;

    @Column(columnDefinition = "text")
    private String reason;

    @Column(nullable = false)
    private Instant changedAt;

    /** A step against the lifecycle's direction (TX.11) — the only kind that needs a reason. */
    public boolean isReversal() {
        return LIFECYCLE_ORDER.indexOf(toStatus) < LIFECYCLE_ORDER.indexOf(fromStatus);
    }

    private static final java.util.List<String> LIFECYCLE_ORDER =
            java.util.List.of("DRAFT", "PUBLISHED", "ACTIVE", "CLOSED", "ARCHIVED");

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        CallStatusChange that = (CallStatusChange) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
