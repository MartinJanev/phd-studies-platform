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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.Hibernate;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.Objects;

/**
 * One field of a конкурс as an administrator corrected it. Maps {@code call_correction} (V33).
 *
 * <p>Written once and never changed — no setters, and {@code @Immutable}. An administrator
 * correcting a конкурс is an override, and an override has to stay visible as one (V10): this
 * row keeps what the field said before, who changed it, and what state the конкурс was in.
 */
@Entity
@Immutable
@Table(name = "call_correction")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CallCorrection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "call_id", nullable = false)
    private Call call;

    /** The {@link Call} property that changed, e.g. {@code selectionCriteria}. */
    @Column(nullable = false, length = 32)
    private String field;

    @Column(columnDefinition = "text")
    private String oldValue;

    @Column(columnDefinition = "text")
    private String newValue;

    /** The конкурс's status at the time: correcting a draft and a published one are not the same act. */
    @Column(nullable = false, length = 16)
    private String callStatus;

    @Column(nullable = false)
    private String actorUser;

    @Column(nullable = false)
    private Instant correctedAt = Instant.now();

    public CallCorrection(Call call, String field, String oldValue, String newValue, String actorUser) {
        this.call = call;
        this.field = field;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.callStatus = call.getStatus();
        this.actorUser = actorUser;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        CallCorrection that = (CallCorrection) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
