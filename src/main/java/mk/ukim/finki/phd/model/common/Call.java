package mk.ukim.finki.phd.model.common;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.Hibernate;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Конкурс (Art. 20). Maps {@code call} (V1). Deadlines live here, never in code (Art. 30).
 * Per-programme facts (slots, thresholds) live on {@link CallStudyProgram}.
 */
@Entity
@Table(name = "call")
@Getter
@Setter
@NoArgsConstructor
public class Call {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 9)
    private String academicYear;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String nameEn;

    @Column(nullable = false, length = 16)
    private String status;

    /** Art. 20(5) организатор/единица. Free text — see the V15 header for why. */
    @Column(nullable = false)
    private String organizerUnit;

    /**
     * Art. 20(5) критериуми за селекција. Null is legal only while DRAFT; the database
     * refuses publication without it (V15).
     */
    @Column(columnDefinition = "text")
    private String selectionCriteria;

    /** Art. 20(5) "и други елементи" — optional by the article's own wording. */
    @Column(columnDefinition = "text")
    private String otherElements;

    // ---- the English version (Art. 20(1), V50 + V52) ----------------------------
    // Required on the step into PUBLISHED for every text that is filled in Macedonian; the
    // назив already had its pair (nameEn) from V1.

    @Column(length = 255)
    private String organizerUnitEn;

    @Column(columnDefinition = "text")
    private String selectionCriteriaEn;

    @Column(columnDefinition = "text")
    private String otherElementsEn;

    /** Optimistic-lock counter (the DB column documented as the version). */
    @Version
    private Integer version;

    private LocalDate publishedOn;

    @Column(nullable = false)
    private LocalDate teachingStartsOn;

    @Column(nullable = false)
    private Instant submissionDeadline;

    @Column(nullable = false)
    private Instant preliminaryListDate;

    @Column(nullable = false)
    private Instant appealDeadline;

    /**
     * Art. 30: рок за одлучување по приговори (V46; frozen after DRAFT by V53). Null on a
     * конкурс that states none — one created before V46, or a fixture — and then
     * {@link #finalListDate} bounds it.
     */
    private Instant appealDecisionDeadline;

    /** The рок by which the совет decides the приговори: the stated one, else the конечна листа. */
    public Instant effectiveAppealDecisionDeadline() {
        return appealDecisionDeadline != null ? appealDecisionDeadline : finalListDate;
    }

    @Column(nullable = false)
    private Instant finalListDate;

    @Column(nullable = false)
    private Instant enrollmentDeadline;

    /** Whether the рок for deciding приговори has passed (soft: flagged, not enforced, V46). */
    public boolean isAppealDecisionOverdue() {
        return appealDecisionDeadline != null && Instant.now().isAfter(appealDecisionDeadline);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Call that = (Call) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
