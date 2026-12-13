package mk.ukim.finki.phd.model.activities;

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
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/**
 * One step of a submission's history. Maps {@code activity_submission_status_change} (V60).
 * Read-only: the only writer is the database guard.
 */
@Entity
@Immutable
@Table(name = "activity_submission_status_change")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ActivitySubmissionStatusChange {

    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "submission_id", nullable = false)
    private ActivitySubmission submission;

    @Column(nullable = false, length = 32)
    private String fromStatus;

    @Column(nullable = false, length = 32)
    private String toStatus;

    @Column(nullable = false, length = 32)
    private String actorRole;

    @Column(nullable = false)
    private String actorUser;

    private String note;

    @Column(nullable = false)
    private Instant changedAt;
}
