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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * What the bell shows: one notice to one account (A42.8c). Maps {@code in_app_notice} (V56).
 *
 * <p>The always-on channel; e-mail ({@link NotificationOutbox}) is in addition to it. The text
 * is rendered from {@link #getTemplate()} and {@link #getParams()} in the reader's language.
 * Only {@link #markRead} changes it afterwards (V56's guard).
 */
@Entity
@Table(name = "in_app_notice")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InAppNotice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipient_user_id", nullable = false)
    private AppUser recipient;

    @Column(nullable = false, length = 64)
    private String template;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, String> params = new LinkedHashMap<>();

    @Column(length = 64)
    private String sourceType;

    private Long sourceId;

    private Instant readAt;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    public InAppNotice(AppUser recipient, String template, Map<String, String> params,
                       String sourceType, Long sourceId) {
        this.recipient = recipient;
        this.template = template;
        this.params = new LinkedHashMap<>(params);
        this.sourceType = sourceType;
        this.sourceId = sourceId;
    }

    public boolean isRead() {
        return readAt != null;
    }

    /** Once; V56 refuses marking it unread again. */
    public void markRead(Instant at) {
        if (readAt == null) readAt = at;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        InAppNotice that = (InAppNotice) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
