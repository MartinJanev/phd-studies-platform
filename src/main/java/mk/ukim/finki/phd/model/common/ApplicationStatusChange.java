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
 * One step of an application's status history. Maps {@code application_status_change} (V2),
 * the audit trail of invariant 6.
 *
 * <p>Read-only on purpose: no setters, and {@code @Immutable}. The only writer is the
 * database's own {@code enforce_status_transition} trigger, which inserts a row for every
 * status change it lets through — Java never creates, edits or deletes one, or the trail
 * would stop being evidence.
 */
@Entity
@Immutable
@Table(name = "application_status_change")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ApplicationStatusChange {

    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Column(nullable = false, length = 32)
    private String fromStatus;

    @Column(nullable = false, length = 32)
    private String toStatus;

    @Column(nullable = false, length = 32)
    private String actorRole;

    /** The acting account's username — a plain string by design, see V9. */
    @Column(nullable = false)
    private String actorUser;

    /** Structured reason (invariant 5); null unless the transition records one. */
    @Column(length = 48)
    private String reasonCode;

    @Column(columnDefinition = "text")
    private String note;

    @Column(nullable = false)
    private Instant changedAt;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        ApplicationStatusChange that = (ApplicationStatusChange) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
