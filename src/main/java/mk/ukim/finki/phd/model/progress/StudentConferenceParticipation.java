package mk.ukim.finki.phd.model.progress;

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

import java.time.LocalDate;
import java.util.Objects;

@Entity
@Table(name = "student_conference_participation")
@Getter
@Setter
@NoArgsConstructor
public class StudentConferenceParticipation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "annual_report_id", nullable = false)
    private DoctoralAnnualReport annualReport;

    @Column(name = "event_name", nullable = false, length = 255)
    private String eventName;

    @Column(length = 255)
    private String organizer;

    @Column(length = 255)
    private String venue;

    @Column(name = "event_start", nullable = false)
    private LocalDate eventStart;

    @Column(name = "event_end", nullable = false)
    private LocalDate eventEnd;

    @Column(name = "participation_role", nullable = false, length = 32)
    private String participationRole;

    @Column(name = "contribution_title", length = 500)
    private String contributionTitle;

    @Column(name = "evidence_reference", length = 1000)
    private String evidenceReference;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        StudentConferenceParticipation that = (StudentConferenceParticipation) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
