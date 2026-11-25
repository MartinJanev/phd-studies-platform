package mk.ukim.finki.phd.model.common;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.util.Objects;

/**
 * A mentor accredited for one конкурс/programme, with how many candidates they may take
 * (Art. 20(3)). Maps {@code call_study_program_mentor} (V3); the key is the pair.
 */
@Entity
@Table(name = "call_study_program_mentor")
@IdClass(CallStudyProgramMentor.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class CallStudyProgramMentor {

    @Id
    @Column(name = "call_study_program_id")
    private Long callStudyProgramId;

    @Id
    @Column(name = "mentor_id")
    private Long mentorId;

    @Column(nullable = false)
    private Integer slots;

    /** Read-only view of the mentor, for showing a name in a picker. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "mentor_id", insertable = false, updatable = false)
    private Mentor mentor;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Key implements Serializable {
        private Long callStudyProgramId;
        private Long mentorId;

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Key key)) return false;
            return Objects.equals(callStudyProgramId, key.callStudyProgramId)
                    && Objects.equals(mentorId, key.mentorId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(callStudyProgramId, mentorId);
        }
    }
}
