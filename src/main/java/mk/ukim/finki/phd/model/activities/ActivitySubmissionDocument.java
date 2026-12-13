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
import org.hibernate.Hibernate;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Instant;
import java.util.Objects;

/**
 * One version of a document of an Art. 42 submission. Maps {@code activity_submission_document}
 * (V62). Insert-only: the database numbers the version and refuses changes and removals.
 */
@Entity
@Table(name = "activity_submission_document")
@Getter
@Setter
@NoArgsConstructor
public class ActivitySubmissionDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "submission_id", nullable = false, updatable = false)
    private ActivitySubmission submission;

    /** An {@code activity_document_type} code: O9_PDS, O11_GK, SEMINAR_PAPER, CONFERENCE_PAPER, PRESENTATION. */
    @Column(nullable = false, length = 32, updatable = false)
    private String documentType;

    /** Assigned by the database: one past the last version of this type. */
    @Generated(event = EventType.INSERT)
    @Column(nullable = false, insertable = false, updatable = false)
    private Short version;

    @Column(nullable = false, length = 512, updatable = false)
    private String fileName;

    @Column(nullable = false, length = 64, updatable = false)
    private String contentType;

    @Column(nullable = false, length = 1024, updatable = false)
    private String storageRef;

    @Column(updatable = false)
    private Long sizeBytes;

    @Column(nullable = false, updatable = false)
    private String uploadedBy;

    @Column(nullable = false, updatable = false)
    private Instant uploadedAt = Instant.now();

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        ActivitySubmissionDocument that = (ActivitySubmissionDocument) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
