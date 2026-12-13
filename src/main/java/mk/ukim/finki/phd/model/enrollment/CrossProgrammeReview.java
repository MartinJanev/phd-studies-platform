package mk.ukim.finki.phd.model.enrollment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import mk.ukim.finki.phd.model.common.Application;
import org.hibernate.Hibernate;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * The совет's review of a selection that has subjects from another study programme (elaborate,
 * p.18, rule 4). Maps {@code cross_programme_review} (V72). Recorded once and never changed: a
 * selection that changes afterwards gets a new review.
 */
@Entity
@Table(name = "cross_programme_review")
@Getter
@Setter
@NoArgsConstructor
public class CrossProgrammeReview {

    /** What the совет found. */
    public enum Outcome {
        /** The contents do not overlap; nothing to do. */
        NO_OVERLAP,
        /** „презема мерки“ — {@link #note} says which. */
        MEASURES
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false, updatable = false)
    private Application application;

    @Column(nullable = false, length = 16, updatable = false)
    private String outcome;

    /** The measures, or an optional remark when there are none. */
    @Column(updatable = false)
    private String note;

    @Column(nullable = false, updatable = false)
    private String reviewedBy;

    @Column(nullable = false, updatable = false)
    private Instant reviewedAt = Instant.now();

    /** The electives that were reviewed. The database fills it from the selection; never add here. */
    @ManyToMany
    @JoinTable(name = "cross_programme_review_course",
            joinColumns = @JoinColumn(name = "review_id"),
            inverseJoinColumns = @JoinColumn(name = "course_id"))
    @OrderBy("name")
    private Set<Course> courses = new LinkedHashSet<>();

    public boolean hasMeasures() {
        return Outcome.MEASURES.name().equals(outcome);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        CrossProgrammeReview that = (CrossProgrammeReview) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
