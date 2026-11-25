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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Претходно завршено образование. Maps {@code prior_education} (V1). One row per
 * completed prior study — the shape Art. 21 requires: U1 sums ects (збирно), U2 tests
 * every row's gpa (посебно). {@code kind} is a String FK to the allowed set (V1 CHECK).
 */
@Entity
@Table(name = "prior_education")
@Getter
@Setter
@NoArgsConstructor
public class PriorEducation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Column(nullable = false, length = 32)
    private String kind;

    @Column(nullable = false)
    private String institution;

    @Column(nullable = false)
    private String programName;

    @Column(nullable = false, precision = 6, scale = 2)
    private BigDecimal ects;

    /** Art. 21: просек по циклус ПОСЕБНО, not a combined average. */
    @Column(nullable = false, precision = 4, scale = 2)
    private BigDecimal gpa;

    @Column(nullable = false)
    private Boolean taughtInEnglish;

    @Column(nullable = false)
    private LocalDate completedOn;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        PriorEducation that = (PriorEducation) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
