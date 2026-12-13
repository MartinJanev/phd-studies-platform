package mk.ukim.finki.phd.model.activities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import mk.ukim.finki.phd.model.common.AppUser;
import org.hibernate.Hibernate;

import java.time.Instant;
import java.util.Objects;

/**
 * The three-member commission of one Art. 42 submission (a seminar paper, or one candidate at a
 * conference). Maps {@code commission} (V77). The status changes only through
 * {@code CommissionTransitionService}; the database guard checks the move and the composition,
 * and writes who proposed and approved it, and when.
 */
@Entity
@Table(name = "commission")
@Getter
@Setter
@NoArgsConstructor
public class Commission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "submission_id", nullable = false, updatable = false)
    private ActivitySubmission submission;

    /** A {@code CommissionStatus} name. */
    @Column(nullable = false, length = 32)
    private String status = "DRAFT";

    // Written by the guard on a status change only.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "proposed_by", insertable = false, updatable = false)
    private AppUser proposedBy;

    @Column(insertable = false, updatable = false, length = 32)
    private String proposedRole;

    @Column(insertable = false, updatable = false)
    private Instant proposedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by", insertable = false, updatable = false)
    private AppUser approvedBy;

    @Column(insertable = false, updatable = false, length = 32)
    private String approvedRole;

    @Column(insertable = false, updatable = false)
    private Instant approvedAt;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Commission that = (Commission) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
