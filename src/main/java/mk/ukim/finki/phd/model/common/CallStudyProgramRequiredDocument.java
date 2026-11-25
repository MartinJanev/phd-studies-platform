package mk.ukim.finki.phd.model.common;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.util.Objects;

/**
 * A document this конкурс/programme requires (Art. 25). Maps
 * {@code call_study_program_required_document} (V5), whose primary key is the pair.
 */
@Entity
@Table(name = "call_study_program_required_document")
@IdClass(CallStudyProgramRequiredDocument.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class CallStudyProgramRequiredDocument {

    @Id
    @Column(name = "call_study_program_id")
    private Long callStudyProgramId;

    @Id
    @Column(name = "document_type_code", length = 32)
    private String documentTypeCode;

    @Column(nullable = false)
    private Boolean mandatory;

    /** Composite key holder for the (конкурс/programme, document type) pair. */
    @Getter
    @Setter
    @NoArgsConstructor
    public static class Key implements Serializable {
        private Long callStudyProgramId;
        private String documentTypeCode;

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Key key)) return false;
            return Objects.equals(callStudyProgramId, key.callStudyProgramId)
                    && Objects.equals(documentTypeCode, key.documentTypeCode);
        }

        @Override
        public int hashCode() {
            return Objects.hash(callStudyProgramId, documentTypeCode);
        }
    }
}
