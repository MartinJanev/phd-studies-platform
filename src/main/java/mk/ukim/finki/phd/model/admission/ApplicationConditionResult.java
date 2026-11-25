package mk.ukim.finki.phd.model.admission;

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
 * One recorded U1–U5 result for an application (V4). The rule LOGIC is computed by the
 * pure {@code eligibility} package; this is where the decision is persisted. The DB
 * enforces the integrity (reason iff NOT_MET, exception only on U2 where granted, etc.),
 * so this entity stores plain codes and lets the schema police them.
 */
@Entity
@Table(name = "application_condition_result")
@Getter
@Setter
@NoArgsConstructor
public class ApplicationConditionResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    /** U1..U5 (FK to eligibility_condition). */
    @Column(nullable = false, length = 4)
    private String conditionCode;

    /** MET / MET_WITH_EXCEPTION / NOT_MET / PENDING. */
    @Column(nullable = false, length = 20)
    private String outcome;

    /** Structured reason (FK to application_rejection_reason); present iff NOT_MET. */
    @Column(length = 48)
    private String reasonCode;

    private String evaluatedBy;

    private Instant evaluatedAt;

    @Column(columnDefinition = "text")
    private String note;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        ApplicationConditionResult that = (ApplicationConditionResult) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
