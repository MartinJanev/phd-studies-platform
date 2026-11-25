package mk.ukim.finki.phd.model.common;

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

/**
 * Кандидатура (Art. 25). Maps {@code application} (V1). Points at a
 * {@link CallStudyProgram} — a candidate applies to a specific programme within a
 * конкурс. Columns added by later migrations (proposed_mentor_id, eligibility_outcome…)
 * are not mapped yet; they join in with their own slices.
 *
 * <p>status is a plain String here (FK to {@code application_status}, V2); transitions
 * are guarded in the database, so this entity is not the place that changes it ad hoc.
 */
@Entity
@Table(name = "application")
@Getter
@Setter
@NoArgsConstructor
public class Application {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "candidate_id", nullable = false)
    private Candidate candidate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "call_study_program_id", nullable = false)
    private CallStudyProgram callStudyProgram;

    /** Art. 26(3): шифра/код. Null while DRAFT; assigned on submission, then immutable. */
    @Column(length = 44)
    private String applicationCode;

    @Column(nullable = false, length = 32)
    private String status;

    /** Optimistic-lock counter (TX.13), as on {@link Call}: a write from a stale copy is refused. */
    @Version
    private Integer version;

    @Column(columnDefinition = "text")
    private String researchInterest;

    private Instant submittedAt;

    /**
     * Overall eligibility outcome (V4, decision D5): ELIGIBLE / ELIGIBLE_WITH_EXCEPTION /
     * INELIGIBLE, or null until decided. status carries ELIGIBLE/INELIGIBLE; this keeps
     * the exception nuance. The DB trigger requires it to agree with the per-condition
     * results, and requires the evaluator + timestamp when set.
     */
    @Column(length = 24)
    private String eligibilityOutcome;

    private String eligibilityEvaluatedBy;

    private Instant eligibilityEvaluatedAt;

    /** Избор/предлог на ментор (V3). Plain id — the mentor is loaded when needed. */
    @Column(name = "proposed_mentor_id")
    private Long proposedMentorId;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Application that = (Application) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
