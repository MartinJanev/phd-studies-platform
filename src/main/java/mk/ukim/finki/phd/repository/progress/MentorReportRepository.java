package mk.ukim.finki.phd.repository.progress;

import mk.ukim.finki.phd.model.progress.MentorReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface MentorReportRepository extends JpaRepository<MentorReport, Long> {

    /** The fetches matter: open-in-view is off, and the screens name the student and programme. */
    @Query("""
           SELECT r FROM MentorReport r
           JOIN FETCH r.student s
           JOIN FETCH s.application a
           JOIN FETCH a.candidate
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           WHERE r.mentor.id = :mentorId
           ORDER BY r.academicYear DESC, r.id DESC
           """)
    List<MentorReport> findForMentor(Long mentorId);

    @Query("""
           SELECT r FROM MentorReport r
           JOIN FETCH r.student s
           JOIN FETCH s.application a
           JOIN FETCH a.candidate
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH r.mentor m
           JOIN FETCH m.professor
           WHERE r.status = 'SUBMITTED' AND r.academicYear = :academicYear
           ORDER BY r.submittedAt
           """)
    List<MentorReport> findSubmittedIn(String academicYear);

    @Query("""
           SELECT r FROM MentorReport r
           JOIN FETCH r.student s
           JOIN FETCH s.application a
           JOIN FETCH a.candidate
           JOIN FETCH a.callStudyProgram csp
           JOIN FETCH csp.studyProgram
           JOIN FETCH r.mentor m
           JOIN FETCH m.professor
           WHERE r.id = :id
           """)
    Optional<MentorReport> findForDisplay(Long id);

    Optional<MentorReport> findByStudentIdAndStatus(Long studentId, String status);

    boolean existsByStudentId(Long studentId);
}
