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
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import org.hibernate.Hibernate;

import java.util.Objects;

/** A person who logs in. Maps {@code app_user} (V9). */
@Entity
@Table(name = "app_user")
@Getter
@Setter
@NoArgsConstructor
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String username;

    /** BCrypt hash — never a plaintext password. */
    @Column(nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    private String fullName;

    @Column(nullable = false, length = 320)
    private String email;

    /** Stored as the {@link ActorRole} code, the same vocabulary the transition guard uses. */
    @Column(nullable = false, length = 32)
    private String role;

    /** Set exactly when this user is a candidate; null for staff (DB-enforced). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "candidate_id")
    private Candidate candidate;

    @Column(nullable = false)
    private Boolean active;

    /** Demo/administration: may switch acting role at runtime. See V10. */
    /** Set exactly when role = MENTOR (DB-enforced), like candidate for CANDIDATE. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "mentor_id")
    private Mentor mentor;

    /** Defaults to false so existing code and tests need not set it explicitly. */
    @Column(name = "can_act_as_any_role", nullable = false)
    private Boolean canActAsAnyRole = false;

    public ActorRole actorRole() {
        return ActorRole.valueOf(role);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        AppUser that = (AppUser) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
