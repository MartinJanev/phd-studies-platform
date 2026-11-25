package mk.ukim.finki.phd.model.admission;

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

import java.time.Instant;
import java.util.Objects;

/**
 * Прилог/доказ attached to a приговор (spec: "прилози/докази"). Maps {@code appeal_document}
 * (V8).
 *
 * <p>The same shape as {@link ApplicationDocument} — metadata only, bytes behind
 * {@code storageRef}, and {@code contentType} a foreign key to
 * {@code allowed_document_format} so a disallowed format is refused by the database. Note
 * {@code appeal_document} has no {@code size_bytes} column, unlike its Art. 25 counterpart.
 */
@Entity
@Table(name = "appeal_document")
@Getter
@Setter
@NoArgsConstructor
public class AppealDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appeal_id", nullable = false)
    private Appeal appeal;

    @Column(nullable = false, length = 512)
    private String fileName;

    @Column(nullable = false, length = 64)
    private String contentType;

    @Column(nullable = false, length = 1024)
    private String storageRef;

    @Column(nullable = false)
    private Instant uploadedAt = Instant.now();

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        AppealDocument that = (AppealDocument) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
