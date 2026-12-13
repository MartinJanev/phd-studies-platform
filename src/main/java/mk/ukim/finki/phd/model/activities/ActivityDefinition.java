package mk.ukim.finki.phd.model.activities;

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
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.model.enumerations.ActivityKind;
import org.hibernate.Hibernate;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * One Art. 42 obligation of a programme: a докторски семинар or a годишна конференција.
 * Maps {@code activity_definition} (V58). Every programme gets five (КОНФ-1, СЕМ-1, КОНФ-2,
 * СЕМ-2, КОНФ-3), worth 18 ЕКТС together (Art. 42(1)); the numbers are rows, not code.
 */
@Entity
@Table(name = "activity_definition")
@Getter
@Setter
@NoArgsConstructor
public class ActivityDefinition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "study_program_id", nullable = false)
    private StudyProgram studyProgram;

    /** An {@link ActivityKind} name. */
    @Column(nullable = false, length = 16)
    private String kind;

    @Column(nullable = false)
    private Short ordinal;

    /** КОНФ-1, СЕМ-1, ... */
    @Column(nullable = false, length = 16)
    private String code;

    @Column(nullable = false)
    private Short semester;

    @Column(nullable = false, precision = 4, scale = 1)
    private BigDecimal ects;

    /** Art. 42(2): the paper must exceed this many pages. Seminars only. */
    private Short minPages;

    /** Art. 42(4): days of notice before a conference. Conferences only. */
    private Short noticeDaysMin;

    private Short presentationMinutes;

    /** Art. 42(4): КОНФ-2 / КОНФ-3 present the reviewed paper of the seminar before them. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "prerequisite_definition_id")
    private ActivityDefinition prerequisite;

    public ActivityKind activityKind() {
        return ActivityKind.valueOf(kind);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        ActivityDefinition that = (ActivityDefinition) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
