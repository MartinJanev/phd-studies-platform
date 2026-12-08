package mk.ukim.finki.phd.model.enrollment;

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
 * Предмет/активност на студиската програма. Maps {@code course} (V22, seeded V23).
 *
 * <p>Sourced from the elaborate (Табела 6.1 for задолжителни, 6.2.1–6.2.3 for
 * изборни), not from the Правилник — the elaborate is what defines which courses
 * exist and what they are worth.
 *
 * <p>{@code code} is nullable on purpose: four courses in the source carry no code
 * at all. Do not "fix" that by inventing one.
 */
@Entity
@Table(name = "course")
@Getter
@Setter
@NoArgsConstructor
public class Course {

    /** Табела 6.2.1 — генерички знаења и вештини за истражување. */
    public static final String CATALOGUE_GENERIC = "GENERIC";
    /** Табела 6.2.2 — изборни на студиската програма КНИ. */
    public static final String CATALOGUE_KNI = "KNI";
    /** Табела 6.2.3 — изборни од студиската програма Информатика. */
    public static final String CATALOGUE_INF = "INF";
    /** Табела 6.1 — задолжителни предмети. */
    public static final String CATALOGUE_CORE = "CORE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** e.g. КНИ-С40, ИНФ-С1, ДОК-Г1. {@code null} where the elaborate gives none. */
    @Column(length = 32)
    private String code;

    @Column(nullable = false, length = 300)
    private String name;

    @Column(nullable = false, precision = 4, scale = 2)
    private BigDecimal ects;

    /** One of the {@code CATALOGUE_*} constants. */
    @Column(nullable = false, length = 16)
    private String catalogue;

    /** задолжителен (true) / изборен (false), per Табела 6.1. */
    @Column(nullable = false)
    private Boolean mandatory;

    @Column(name = "semester_min", nullable = false)
    private Short semesterMin;

    @Column(name = "semester_max", nullable = false)
    private Short semesterMax;

    /** Научна област, as the elaborate states it. */
    @Column(name = "science_area", length = 120)
    private String scienceArea;

    @Column(nullable = false)
    private Boolean active = true;

    /** "КНИ-С40 — Визуелизација на информации", or just the name when there is no code. */
    public String displayName() {
        return code == null ? name : code + " — " + name;
    }

    /** Whether this course may be taken in the given semester. */
    public boolean availableInSemester(int semester) {
        return semester >= semesterMin && semester <= semesterMax;
    }

    /** True when the course comes from another study programme (Информатика). */
    public boolean fromOtherStudyProgram() {
        return CATALOGUE_INF.equals(catalogue);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Course that = (Course) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
