package mk.ukim.finki.phd.model.common;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A kind of document a конкурс can require (Art. 25). Maps {@code document_type} (V5). */
@Entity
@Table(name = "document_type")
@Getter
@Setter
@NoArgsConstructor
public class DocumentType {

    @Id
    @Column(length = 32)
    private String code;

    @Column(name = "is_minimal", nullable = false)
    private Boolean minimal;

    @Column(nullable = false)
    private String description;

    /** Display order on the upload form and the checklist (V14). */
    @Column(name = "sort_order", nullable = false)
    private Short sortOrder;
}
