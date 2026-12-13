package mk.ukim.finki.phd.model.activities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import mk.ukim.finki.phd.model.common.AppUser;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/**
 * The записник of one candidate at an annual conference (A42.5a, V74 {@code conference_outcome}):
 * ОСВОЕНИ ЕКТС ({@code PASSED}) or НЕОСВОЕНИ ЕКТС ({@code NOT_PASSED}). Read-only here: it is
 * written through {@code ConferenceSessionService}, whose native statements the database guard
 * checks and stamps with the recording member.
 */
@Entity
@Immutable
@Table(name = "conference_outcome")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConferenceOutcome {

    @Id
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "submission_id", nullable = false)
    private ActivitySubmission submission;

    @Column(nullable = false, length = 32)
    private String outcome;

    private String note;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recorded_by", nullable = false)
    private AppUser recordedBy;

    @Column(nullable = false, length = 32)
    private String recordedRole;

    @Column(nullable = false)
    private Instant recordedAt;

    /** 1 when recorded, +1 on every change; a signature attests one version (V74). */
    @Column(nullable = false)
    private Integer version;
}
