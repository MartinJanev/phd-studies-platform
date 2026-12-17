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
 * One extension of an OPEN event's submission deadline. Maps {@code activity_event_deadline_change}
 * (V80). Read-only: the only writer is the database guard ({@code activity_event_deadline_tg}).
 */
@Entity
@Immutable
@Table(name = "activity_event_deadline_change")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ActivityEventDeadlineChange {

    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private ActivityEvent event;

    @Column(nullable = false)
    private Instant oldDeadline;

    @Column(nullable = false)
    private Instant newDeadline;

    @Column(nullable = false, length = 32)
    private String actorRole;

    @Column(nullable = false)
    private String actorUser;

    private String note;

    @Column(nullable = false)
    private Instant changedAt;
}
