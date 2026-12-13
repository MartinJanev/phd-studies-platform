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
 * One commission member's signature on a {@link ConferenceOutcome} (V78). Read-only: a member
 * signs through {@code ConferenceSessionService}; a change of the outcome clears the signatures.
 * It keeps what the signed записник showed — the outcome, the member's name, acting role and
 * seat — so later changes of the mentor, the school representative or the account do not rewrite it.
 */
@Entity
@Immutable
@Table(name = "conference_outcome_signature")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConferenceOutcomeSignature {

    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "outcome_id", nullable = false)
    private ConferenceOutcome outcome;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "app_user_id", nullable = false)
    private AppUser user;

    /** The version of the record this signature attests. */
    @Column(nullable = false)
    private Integer outcomeVersion;

    @Column(nullable = false, length = 32)
    private String signedOutcome;

    @Column(nullable = false, length = 32)
    private String signedRole;

    /** MENTOR, SCHOOL or HEAD when signed; null if the member held none of these seats. */
    @Column(length = 16)
    private String signedSeat;

    @Column(nullable = false)
    private String signedName;

    @Column(nullable = false)
    private Instant signedAt;
}
