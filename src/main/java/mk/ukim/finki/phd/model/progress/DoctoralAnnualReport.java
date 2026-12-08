package mk.ukim.finki.phd.model.progress;

import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.Hibernate;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "doctoral_annual_report")
@Getter
@Setter
@NoArgsConstructor
public class DoctoralAnnualReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctoral_student_id", nullable = false)
    private DoctoralStudent student;

    @Column(name = "academic_year", nullable = false, length = 9)
    private String academicYear;

    @Column(name = "research_progress", nullable = false, columnDefinition = "text")
    private String researchProgress = "";

    @Column(name = "completed_work", nullable = false, columnDefinition = "text")
    private String completedWork = "";

    @Column(nullable = false, columnDefinition = "text")
    private String challenges = "";

    @Column(name = "next_year_plan", nullable = false, columnDefinition = "text")
    private String nextYearPlan = "";

    @Column(nullable = false, length = 32)
    private String status = "DRAFT";

    /** Optimistic-lock counter (TX.13), as on {@code Call}: a write from a stale copy is refused. */
    @Version
    private Integer version;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "mentor_feedback", columnDefinition = "text")
    private String mentorFeedback;

    @Column(name = "mentor_reviewed_by")
    private String mentorReviewedBy;

    @Column(name = "mentor_reviewed_at")
    private Instant mentorReviewedAt;

    @Column(name = "coordinator_feedback", columnDefinition = "text")
    private String coordinatorFeedback;

    @Column(name = "coordinator_reviewed_by")
    private String coordinatorReviewedBy;

    @Column(name = "coordinator_reviewed_at")
    private Instant coordinatorReviewedAt;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private Instant updatedAt;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        DoctoralAnnualReport that = (DoctoralAnnualReport) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
