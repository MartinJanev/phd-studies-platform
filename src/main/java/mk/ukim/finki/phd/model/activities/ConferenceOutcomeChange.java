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
import mk.ukim.finki.phd.model.common.AppUser;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/**
 * One step in the history of a conference outcome (V78 {@code conference_outcome_change}):
 * RECORDED, CHANGED, SIGNED, or UNSIGNED (a signature cleared by a change). The only writer is
 * the database.
 */
@Entity
@Immutable
@Table(name = "conference_outcome_change")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConferenceOutcomeChange {

    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "outcome_id", nullable = false)
    private ConferenceOutcome conferenceOutcome;

    @Column(nullable = false, length = 16)
    private String action;

    @Column(nullable = false, length = 32)
    private String outcome;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "signer_user_id")
    private AppUser signer;

    @Column(nullable = false, length = 32)
    private String actorRole;

    @Column(nullable = false)
    private String actorUser;

    private String note;

    @Column(nullable = false)
    private Instant changedAt;
}
