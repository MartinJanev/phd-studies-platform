package mk.ukim.finki.phd.model;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * The per-programme slice of a конкурс (Art. 20(5), 23(2)). Maps
 * {@code call_study_program} (V1): slots, tuition and the configurable U1/U2/U3
 * thresholds for one (конкурс, programme).
 */
@Entity
@Table(name = "call_study_program")
@Getter
@Setter
@NoArgsConstructor
public class CallStudyProgram {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "call_id", nullable = false)
    private Call call;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "study_program_id", nullable = false)
    private StudyProgram studyProgram;

    @Column(nullable = false)
    private Integer availableSlots;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal tuitionAmount;

    @Column(nullable = false, length = 3)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String tuitionCurrency;

    @Column(nullable = false, precision = 6, scale = 2)
    private BigDecimal ectsMin;

    @Column(nullable = false, precision = 6, scale = 2)
    private BigDecimal ectsMinIntegrated;

    @Column(nullable = false, precision = 4, scale = 2)
    private BigDecimal gpaMin;

    /** Art. 21 exception floor; null when the programme grants no exception. */
    @Column(precision = 4, scale = 2)
    private BigDecimal gpaMinException;

    @Column(nullable = false, length = 8)
    private String englishLevelMin;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        CallStudyProgram that = (CallStudyProgram) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
