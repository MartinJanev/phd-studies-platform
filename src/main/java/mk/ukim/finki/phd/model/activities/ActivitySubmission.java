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
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import org.hibernate.Hibernate;

import java.util.Objects;

/**
 * A doctoral student's пријава (O9-ПДС / O11-ГК) to an Art. 42 event. Maps
 * {@code activity_submission} (V60). The status changes only through
 * {@code ActivitySubmissionTransitionService}; V60 and V61 check every move.
 */
@Entity
@Table(name = "activity_submission")
@Getter
@Setter
@NoArgsConstructor
public class ActivitySubmission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctoral_student_id", nullable = false, updatable = false)
    private DoctoralStudent student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false, updatable = false)
    private ActivityEvent event;

    @Column(nullable = false, length = 500)
    private String title;

    /** The paper's length; Art. 42(2) sets a floor for seminars. */
    private Short pageCount;

    /** An {@code ActivitySubmissionStatus} name. */
    @Column(nullable = false, length = 32)
    private String status = "DRAFT";

    /** Order of presentation on a conference's agenda (Art. 42(4)). */
    private Short agendaPosition;

    /** КОНФ-2 / КОНФ-3: the student's reviewed seminar paper being presented (Art. 42(4)). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "prerequisite_submission_id")
    private ActivitySubmission prerequisite;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        ActivitySubmission that = (ActivitySubmission) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
