package mk.ukim.finki.phd.repository.enrollment;

import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.List;

public interface DoctoralStudentRepository extends JpaRepository<DoctoralStudent, Long> {

    Optional<DoctoralStudent> findByApplicationId(Long applicationId);

    /** Application id and матичен број of every досие — the admin list marks those rows. */
    @Query("SELECT d.application.id, d.matriculationNumber FROM DoctoralStudent d")
    List<Object[]> findApplicationIdsAndMatriculationNumbers();

    @Query("""
           SELECT d FROM DoctoralStudent d
           JOIN FETCH d.application a
           JOIN FETCH a.candidate
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           WHERE a.candidate.id = :candidateId
           ORDER BY d.enrolledAt DESC
           """)
    List<DoctoralStudent> findForCandidate(Long candidateId);

    @Query("""
           SELECT d FROM DoctoralStudent d
           JOIN FETCH d.application a
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           JOIN FETCH a.candidate
           WHERE a.id = :applicationId
           """)
    Optional<DoctoralStudent> findByApplicationIdForDisplay(Long applicationId);

    /** The students admitted under a mentor (application.proposed_mentor_id, V3) — Art. 47(1)'s "студентот". */
    @Query("""
           SELECT d FROM DoctoralStudent d
           JOIN FETCH d.application a
           JOIN FETCH a.candidate c
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           WHERE a.proposedMentorId = :mentorId
           ORDER BY c.lastName, c.firstName, d.id
           """)
    List<DoctoralStudent> findForMentor(Long mentorId);

    /**
     * Who may still apply for this Art. 42 obligation: the programme's enrolled students (V60 takes
     * no one else's пријава) without a live submission for it (V66, activity_submission_one_obligation_uq).
     * The semester is not checked: it is not stored yet (A42.0d).
     */
    @Query("""
           SELECT d FROM DoctoralStudent d
           JOIN FETCH d.application a
           JOIN FETCH a.candidate
           JOIN ActivityDefinition def ON def.studyProgram = a.callStudyProgram.studyProgram
           WHERE def.id = :definitionId AND d.academicStatus = 'ENROLLED_DOCTORAL'
             AND NOT EXISTS (SELECT s.id FROM ActivitySubmission s
                              WHERE s.student = d AND s.event.definition = def
                                AND s.status NOT IN ('DRAFT', 'WITHDRAWN', 'NOT_PASSED'))
           ORDER BY d.id
           """)
    List<DoctoralStudent> findWithOpenObligation(Long definitionId);

    /** Every student, with what the staff list shows (open-in-view is off). */
    @Query("""
           SELECT d FROM DoctoralStudent d
           JOIN FETCH d.application a
           JOIN FETCH a.candidate c
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           ORDER BY c.lastName, c.firstName, d.id
           """)
    List<DoctoralStudent> findAllForDisplay();

    @Query("""
           SELECT d FROM DoctoralStudent d
           JOIN FETCH d.application a
           JOIN FETCH a.candidate
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH csp.call
           WHERE d.id = :id
           """)
    Optional<DoctoralStudent> findByIdForDisplay(Long id);

    /** When a student last had a semester recorded or returned to studying, whichever is later. */
    interface LastActivity {
        Long getStudentId();
        java.time.Instant getChangedAt();
    }

    @Query(value = """
           SELECT x.student_id AS "studentId", max(x.changed_at) AS "changedAt"
             FROM (SELECT student_id, changed_at FROM student_semester_change
                   UNION ALL
                   SELECT doctoral_student_id, changed_at FROM doctoral_student_status_change
                    WHERE to_status = 'ENROLLED_DOCTORAL') x
            WHERE x.student_id IN (:studentIds)
            GROUP BY x.student_id
           """, nativeQuery = true)
    List<LastActivity> lastActivity(java.util.Collection<Long> studentIds);
}
