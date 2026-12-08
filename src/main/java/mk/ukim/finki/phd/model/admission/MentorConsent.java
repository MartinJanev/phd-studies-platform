package mk.ukim.finki.phd.model.admission;

import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Mentor;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.Hibernate;

import java.time.Instant;
import java.util.Objects;

/** Согласност за менторство (Art. 31). Maps {@code mentor_consent} (V3). */
@Entity
@Table(name = "mentor_consent")
@Getter
@Setter
@NoArgsConstructor
public class MentorConsent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mentor_id", nullable = false)
    private Mentor mentor;

    /** INITIAL при конкурирање, FINAL по прием (Art. 31). */
    @Column(nullable = false, length = 16)
    private String stage;

    @Column(nullable = false)
    private Boolean granted;

    @Column(length = 255)
    private String documentRef;

    @Column(nullable = false)
    private Instant decidedAt = Instant.now();

    @Column(columnDefinition = "text")
    private String note;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        MentorConsent that = (MentorConsent) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
