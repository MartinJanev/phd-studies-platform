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

import java.util.Objects;

/**
 * Наставник — the person. Maps {@code professor} (V22).
 *
 * <p>Split out of {@link Mentor} because the two are not the same role: the
 * elaborate's Табела 7.1 lists 51 наставници who teach the programme's electives,
 * most of whom are not accredited doctoral mentors. Being an accredited ментор
 * (Art. 20(3), with slots per конкурс) is a role held <em>on top of</em> this —
 * see {@link Mentor#getProfessor()}.
 *
 * <p>{@code email} is nullable: the elaborate records no contact details, so the
 * 51 seeded from it have none.
 */
@Entity
@Table(name = "professor")
@Getter
@Setter
@NoArgsConstructor
public class Professor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String firstName;

    @Column(nullable = false, length = 100)
    private String lastName;

    @Column(length = 320)
    private String email;

    /** e.g. д-р, проф. д-р. */
    @Column(length = 64)
    private String title;

    @Column(nullable = false)
    private Boolean active = true;

    /** Наставно-научно звање: FULL, ASSOCIATE or ASSISTANT (доцент); null = not recorded (V55). */
    @Column(length = 16)
    private String academicRank;

    @Column(nullable = false)
    private Boolean retired = false;

    /**
     * Art. 45(1): a редовен or вонреден професор, or a редовен професор во пензија. A rank not
     * recorded passes (open question #20). Mirrors V55's call_study_program_mentor_eligibility_tg.
     */
    public boolean mayMentor() {
        return !"ASSISTANT".equals(academicRank)
                && !("ASSOCIATE".equals(academicRank) && Boolean.TRUE.equals(retired));
    }

    public String displayName() {
        return (title == null ? "" : title + " ") + firstName + " " + lastName;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Professor that = (Professor) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
