package mk.ukim.finki.phd.model.enrollment;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.Hibernate;

import java.time.Instant;
import java.util.Objects;

/**
 * One of the three Art. 32(2) signatures on a {@link StudyContract}.
 *
 * <p>{@code signatoryRole} is {@code STUDENT} / {@code HEAD} / {@code DEAN} — the CHECK
 * on {@code study_contract_signature} names those three and nothing else. HEAD is stored
 * as HEAD even when the acting user is a координатор: раководител vs координатор is still
 * an open question, and this column is how we sidestep it (open-regulatory-questions.md #4).
 */
@Entity
@Table(name = "study_contract_signature")
@Getter
@Setter
@NoArgsConstructor
public class StudyContractSignature {

    @EmbeddedId
    private StudyContractSignatureId id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("studyContractId")
    @JoinColumn(name = "study_contract_id", nullable = false)
    private StudyContract studyContract;

    @Column(nullable = false)
    private String signedBy;

    @Column(nullable = false)
    private Instant signedAt = Instant.now();

    public String getSignatoryRole() {
        return id == null ? null : id.getSignatoryRole();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        StudyContractSignature that = (StudyContractSignature) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
