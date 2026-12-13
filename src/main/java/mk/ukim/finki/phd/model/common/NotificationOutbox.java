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
 * One e-mail to one account, waiting for or recording its delivery. Maps
 * {@code notification_outbox} (V55, A42.8b).
 *
 * <p>Written PENDING by {@code NotificationService.enqueue} in the caller's transaction (A42.8c);
 * the dispatcher (A42.8d) copies the address and sends it. What it says (template, params,
 * locale, source) is fixed at enqueue, and V55's guard refuses any change to a SENT row.
 */
@Entity
@Table(name = "notification_outbox")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationOutbox {

    public static final String PENDING = "PENDING";
    public static final String SENT = "SENT";
    public static final String FAILED = "FAILED";
    public static final String NO_ADDRESS = "NO_ADDRESS";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipient_user_id", nullable = false, updatable = false)
    private AppUser recipient;

    /** {@code app_user.email} as the dispatcher read it; null until then. */
    @Column(length = 320)
    private String recipientEmail;

    @Column(nullable = false, length = 64, updatable = false)
    private String template;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb", updatable = false)
    private Map<String, String> params = new LinkedHashMap<>();

    @Column(nullable = false, length = 8, updatable = false)
    private String locale;

    @Column(nullable = false, length = 16)
    private String status = PENDING;

    @Column(nullable = false)
    private Integer attempts = 0;

    @Column(nullable = false)
    private Instant nextAttemptAt = Instant.now();

    /** Why the latest failed attempt failed; kept when a later one succeeds. */
    @Column(columnDefinition = "text")
    private String lastError;

    private Instant sentAt;

    @Column(length = 64, updatable = false)
    private String sourceType;

    @Column(updatable = false)
    private Long sourceId;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(nullable = false)
    private Instant updatedAt = Instant.now();

    public NotificationOutbox(AppUser recipient, String template, Map<String, String> params, String locale,
                              String sourceType, Long sourceId) {
        this.recipient = recipient;
        this.template = template;
        this.params = new LinkedHashMap<>(params);
        this.locale = locale;
        this.sourceType = sourceType;
        this.sourceId = sourceId;
    }

    // The dispatcher's steps (A42.8d). Each leaves the row in a shape V55's status check accepts.

    /** An attempt to send to {@code address} starts; it counts even if it fails. */
    public void beginAttempt(String address) {
        this.recipientEmail = address;
        this.attempts++;
    }

    public void markSent(Instant at) {
        this.status = SENT;
        this.sentAt = at;
    }

    /** The attempt failed; try again at {@code next}. */
    public void retryAt(Instant next, String error) {
        this.nextAttemptAt = next;
        this.lastError = error;
    }

    /** The last attempt failed; give up. */
    public void markFailed(String error) {
        this.status = FAILED;
        this.lastError = error;
    }

    /** The account has no address. Also drops one copied by an earlier failed attempt. */
    public void markNoAddress() {
        this.status = NO_ADDRESS;
        this.recipientEmail = null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        NotificationOutbox that = (NotificationOutbox) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
