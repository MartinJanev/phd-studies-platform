package mk.ukim.finki.phd.model.common;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.Hibernate;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Студиска програма, трет циклус. Maps {@code study_program} (V1). DB-managed audit
 * columns (created_at/updated_at) are intentionally not mapped.
 */
@Entity
@Table(name = "study_program")
@Getter
@Setter
@NoArgsConstructor
public class StudyProgram {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String nameEn;

    /** Art. 33(1): најмалку три години. */
    @Column(nullable = false)
    private Short durationYears;

    /** Art. 33(1): најмалку 180 ЕКТС-кредити. */
    @Column(nullable = false, precision = 6, scale = 2)
    private BigDecimal totalEcts;

    @Column(nullable = false)
    private Boolean active;

    // Art. 74(1) and Art. 34(1), V41. Read-only here: no screen sets them, and Hibernate names
    // every column in its INSERT, which would replace the database's defaults with NULL.

    /** Art. 74(1): „во еден семестар запишуваат до 30 ЕКТС-кредити“. */
    @Column(insertable = false, updatable = false)
    private BigDecimal semesterEctsMax;

    /** Art. 34(1): one generic elective. */
    @Column(insertable = false, updatable = false)
    private Short genericElectives;

    /** Art. 34(1): five advanced courses. */
    @Column(insertable = false, updatable = false)
    private Short advancedElectives;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        StudyProgram that = (StudyProgram) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
