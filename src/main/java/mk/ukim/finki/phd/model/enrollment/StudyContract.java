package mk.ukim.finki.phd.model.enrollment;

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
 * Договор за студирање (Art. 32). Maps {@code study_contract} (V6).
 *
 * <p>One contract per application ({@code study_contract_application_uq}). The database
 * refuses generation unless the application is {@code FINAL_ACCEPTED} or already
 * {@code ENROLLED}.
 */
@Entity
@Table(name = "study_contract")
@Getter
@Setter
@NoArgsConstructor
public class StudyContract {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false, unique = true)
    private Application application;

    @Column(nullable = false, length = 64, unique = true)
    private String contractNumber;

    @Column(nullable = false)
    private Instant generatedAt = Instant.now();

    @Column(columnDefinition = "text")
    private String note;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        StudyContract that = (StudyContract) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
