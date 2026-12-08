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

import java.util.Objects;

/**
 * Акредитиран ментор (Art. 20(3)) — an accreditation role held by a {@link Professor}.
 * Maps {@code mentor} (V3, restructured in V22).
 *
 * <p>Accreditation per конкурс, with slot counts, lives in
 * {@code call_study_program_mentor}.
 */
@Entity
@Table(name = "mentor")
@Getter
@Setter
@NoArgsConstructor
public class Mentor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * The person holding this accreditation. One mentor role per professor
     * ({@code mentor_professor_uq}).
     *
     * <p>The person's name, title and email moved to {@link Professor} in V22 —
     * keeping copies here would have let the two drift apart.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "professor_id", nullable = false)
    private Professor professor;

    /**
     * Whether the mentor accreditation is current. Deliberately separate from
     * {@link Professor#getActive()}: a professor may remain active teaching staff
     * while their doctoral-mentor accreditation is withdrawn.
     */
    @Column(nullable = false)
    private Boolean active = true;

    public String displayName() {
        return professor.displayName();
    }

    public String getEmail() {
        return professor.getEmail();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        Mentor that = (Mentor) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
