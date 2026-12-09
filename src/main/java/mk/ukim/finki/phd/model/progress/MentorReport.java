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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import mk.ukim.finki.phd.model.common.Mentor;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import org.hibernate.Hibernate;

import java.time.Instant;
import java.util.Objects;

/**
 * The mentor's written yearly report to the совет на студиската програма, evaluating the
 * student's work (Art. 47(1), TX.21). Maps {@code mentor_report} (V42).
 *
 * <p>A draft until the mentor submits it; submitted, it is the совет's record and V42 refuses
 * any change. Not V26's {@link DoctoralAnnualReport}, which the student writes.
 */
@Entity
@Table(name = "mentor_report")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MentorReport {

    public static final String DRAFT = "DRAFT";
    public static final String SUBMITTED = "SUBMITTED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctoral_student_id", nullable = false)
    private DoctoralStudent student;

    /** The author: the student's own mentor (V42's trigger checks it). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mentor_id", nullable = false)
    private Mentor mentor;

    @Column(nullable = false, length = 9)
    private String academicYear;

    /** „писмен извештај ... во кој се вреднува успешноста на студентот“. */
    @Column(nullable = false, columnDefinition = "text")
    private String evaluation = "";

    @Column(nullable = false, length = 16)
    private String status = DRAFT;

    private String submittedBy;

    private Instant submittedAt;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    @Column(nullable = false)
    private Instant updatedAt = Instant.now();

    public MentorReport(DoctoralStudent student, Mentor mentor, String academicYear) {
        this.student = student;
        this.mentor = mentor;
        this.academicYear = academicYear;
    }

    public boolean isDraft() {
        return DRAFT.equals(status);
    }

    /** Edit the draft. The database refuses it once submitted; the service refuses it first. */
    public void revise(String academicYear, String evaluation) {
        this.academicYear = academicYear;
        this.evaluation = evaluation == null ? "" : evaluation;
    }

    /** File it with the совет. From here it is final. */
    public void markSubmitted(String submittedBy, Instant submittedAt) {
        this.status = SUBMITTED;
        this.submittedBy = submittedBy;
        this.submittedAt = submittedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) return false;
        MentorReport that = (MentorReport) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
