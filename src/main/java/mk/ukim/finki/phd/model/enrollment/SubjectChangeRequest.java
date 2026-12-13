package mk.ukim.finki.phd.model.enrollment;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import mk.ukim.finki.phd.model.common.Application;
import org.hibernate.Hibernate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Молба за промена на избраните предмети (Art. 37(3)) and the совет's decision on it
 * (Art. 37(4)). The mentor carries out the approved subjects together (V67).
 */
@Entity
@Table(name = "subject_change_request")
@Getter
@Setter
@NoArgsConstructor
public class SubjectChangeRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false, updatable = false)
    private Application application;

    @Column(nullable = false, length = 32, updatable = false)
    private String requestedByRole;

    @Column(nullable = false, updatable = false)
    private String requestedBy;

    @Column(nullable = false, updatable = false)
    private String rationale;

    /** Art. 37(3): the fee is a University act; this is only its reference. */
    private String feeReference;

    @Column(nullable = false, updatable = false)
    private Instant submittedAt = Instant.now();

    /** APPROVED or REJECTED; null until the совет decides. */
    @Column(length = 16)
    private String decision;

    private String decisionRationale;

    private String decidedBy;

    private Instant decidedAt;

    private Instant appliedAt;

    private String appliedBy;

    @OneToMany(mappedBy = "request", cascade = CascadeType.PERSIST)
    @OrderBy("action desc, id")
    private List<SubjectChangeRequestItem> items = new ArrayList<>();

    public boolean isDecided() {
        return decision != null;
    }

    public boolean canApply() {
        return "APPROVED".equals(decision) && appliedAt == null && !items.isEmpty();
    }

    public void addItem(Course course, String action) {
        SubjectChangeRequestItem item = new SubjectChangeRequestItem();
        item.setRequest(this);
        item.setCourse(course);
        item.setAction(action);
        items.add(item);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        SubjectChangeRequest that = (SubjectChangeRequest) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
