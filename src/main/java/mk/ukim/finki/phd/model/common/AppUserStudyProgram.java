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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.Hibernate;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.Objects;

/**
 * One студиска програма a programme-scoped account — today the координатор — may act on.
 * Maps {@code app_user_study_program} (V36).
 *
 * <p>Written once: an assignment is granted or removed, never edited, so there are no
 * setters. Who granted it stays on the row.
 */
@Entity
@Immutable
@Table(name = "app_user_study_program")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AppUserStudyProgram {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "app_user_id", nullable = false)
    private AppUser appUser;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "study_program_id", nullable = false)
    private StudyProgram studyProgram;

    @Column(nullable = false)
    private String assignedBy;

    @Column(nullable = false)
    private Instant assignedAt = Instant.now();

    public AppUserStudyProgram(AppUser appUser, StudyProgram studyProgram, String assignedBy) {
        this.appUser = appUser;
        this.studyProgram = studyProgram;
        this.assignedBy = assignedBy;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        AppUserStudyProgram that = (AppUserStudyProgram) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
