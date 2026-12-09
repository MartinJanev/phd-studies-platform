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

    /**
     * Art. 8: the Стручен совет confirmed this programme's list of mentors (V47). Read-only
     * here: written only by {@code CallStudyProgramRepository.confirmMentorList}, and cleared
     * by the database when a DRAFT's list changes, so a stale copy must never write it back.
     */
    @Column(insertable = false, updatable = false)
    private java.time.Instant mentorListConfirmedAt;

    @Column(insertable = false, updatable = false)
    private String mentorListConfirmedBy;

    public boolean isMentorListConfirmed() {
        return mentorListConfirmedAt != null;
    }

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

    /** Art. 21: the совет's additional conditions for the 7.50 exception; required with it (V48). */
    private String gpaExceptionConditions;

    /** Art. 20(1), V50: the English counterpart of {@link #gpaExceptionConditions}. */
    @Column(columnDefinition = "text")
    private String gpaExceptionConditionsEn;

    @Column(nullable = false, length = 8)
    private String englishLevelMin;

    /**
     * Art. 20(5) времетраење на студиите, as <em>this конкурс</em> states it (V15).
     * Restated per programme because one конкурс may advertise programmes of different
     * lengths. Null means the конкурс states no duration of its own and the study
     * programme's own duration stands — so read it through
     * {@link #effectiveDurationYears()}, never directly.
     */
    private Short studyDurationYears;

    /** Art. 20(5) "и другите давачки", beyond {@link #tuitionAmount} (V15). */
    @Column(columnDefinition = "text")
    private String otherFees;

    /**
     * Art. 20(5) условите за запишување, as the конкурс states them (V15).
     * <strong>Prose only.</strong> U1–U3 are evaluated from {@link #ectsMin},
     * {@link #gpaMin} and {@link #englishLevelMin}; nothing may parse this text.
     */
    @Column(columnDefinition = "text")
    private String admissionConditions;

    /** Art. 23(2) / U5 дополнителни услови — the text the U5 decision is taken against. */
    @Column(columnDefinition = "text")
    private String additionalConditions;

    // ---- the English version of the three texts above (Art. 20(1), V50, TX.19) --

    @Column(columnDefinition = "text")
    private String otherFeesEn;

    @Column(columnDefinition = "text")
    private String admissionConditionsEn;

    @Column(columnDefinition = "text")
    private String additionalConditionsEn;

    /**
     * The duration this конкурс advertises for the programme (Art. 20(5)): its own value
     * where it states one, otherwise the study programme's.
     */
    public Short effectiveDurationYears() {
        return studyDurationYears != null ? studyDurationYears : studyProgram.getDurationYears();
    }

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
