package mk.ukim.finki.phd.model.admission;

import mk.ukim.finki.phd.model.common.CallStudyProgram;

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

import java.time.Instant;
import java.util.Objects;

/**
 * Published admission lists (Art. 26, 27, 29). Maps {@code admission_list} (V7).
 */
@Entity
@Table(name = "admission_list")
@Getter
@Setter
@NoArgsConstructor
public class AdmissionList {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "call_study_program_id", nullable = false)
    private CallStudyProgram callStudyProgram;

    @Column(name = "list_type", nullable = false, length = 24)
    private String listType;

    @Column(nullable = false)
    private boolean published = false;

    private Instant publishedAt;

    private String publishedBy;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        AdmissionList that = (AdmissionList) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
