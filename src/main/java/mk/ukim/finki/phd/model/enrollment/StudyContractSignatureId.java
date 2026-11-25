package mk.ukim.finki.phd.model.enrollment;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/** Composite key of {@link StudyContractSignature}: contract + Art. 32(2) signatory role. */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@EqualsAndHashCode
public class StudyContractSignatureId implements Serializable {

    @Column(name = "study_contract_id", nullable = false)
    private Long studyContractId;

    @Column(name = "signatory_role", nullable = false, length = 16)
    private String signatoryRole;

    public StudyContractSignatureId(Long studyContractId, String signatoryRole) {
        this.studyContractId = studyContractId;
        this.signatoryRole = signatoryRole;
    }
}
