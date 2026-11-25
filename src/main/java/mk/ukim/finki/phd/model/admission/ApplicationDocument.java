package mk.ukim.finki.phd.model.admission;

import mk.ukim.finki.phd.model.common.Application;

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
 * An attached document (Art. 25). Maps {@code application_document} (V5).
 *
 * <p>Only metadata lives here — {@code storageRef} points at the stored bytes.
 * {@code contentType} is a foreign key to {@code allowed_document_format}, so a
 * disallowed format is refused by the database, not merely by the upload form.
 */
@Entity
@Table(name = "application_document")
@Getter
@Setter
@NoArgsConstructor
public class ApplicationDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Column(name = "document_type_code", nullable = false, length = 32)
    private String documentTypeCode;

    @Column(nullable = false, length = 512)
    private String fileName;

    @Column(nullable = false, length = 64)
    private String contentType;

    @Column(nullable = false, length = 1024)
    private String storageRef;

    private Long sizeBytes;

    @Column(nullable = false)
    private Instant uploadedAt = Instant.now();

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        ApplicationDocument that = (ApplicationDocument) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
