package mk.ukim.finki.phd.repository.enrollment;

import mk.ukim.finki.phd.model.enrollment.CrossProgrammeReview;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CrossProgrammeReviewRepository extends JpaRepository<CrossProgrammeReview, Long> {

    /** One selection that waits for the совет, as {@code selection_needing_council_review} has it. */
    interface OpenCase {
        Long getApplicationId();

        String getApplicationCode();

        String getFirstName();

        String getLastName();

        Long getStudyProgramId();

        String getProgrammeCode();

        Long getFromOtherProgramme();

        Boolean getAnySigned();
    }

    @Query(value = """
            SELECT v.application_id             AS "applicationId",
                   a.application_code           AS "applicationCode",
                   cd.first_name                AS "firstName",
                   cd.last_name                 AS "lastName",
                   sp.id                        AS "studyProgramId",
                   sp.code                      AS "programmeCode",
                   v.courses_from_other_program AS "fromOtherProgramme",
                   v.any_signed                 AS "anySigned"
              FROM selection_needing_council_review v
              JOIN application a          ON a.id = v.application_id
              JOIN candidate cd           ON cd.id = a.candidate_id
              JOIN call_study_program csp ON csp.id = a.call_study_program_id
              JOIN study_program sp       ON sp.id = csp.study_program_id
             ORDER BY v.any_signed DESC, v.application_id
            """, nativeQuery = true)
    List<OpenCase> findOpenCases();

    @Query(value = "SELECT EXISTS (SELECT 1 FROM selection_needing_council_review WHERE application_id = :applicationId)",
            nativeQuery = true)
    boolean isOpen(@Param("applicationId") Long applicationId);

    /** The newest review that still covers every elective chosen now; empty if the case is open. */
    @Query(value = "SELECT * FROM cross_programme_review WHERE id = covering_cross_programme_review(:applicationId)",
            nativeQuery = true)
    Optional<CrossProgrammeReview> findCovering(@Param("applicationId") Long applicationId);

    @Query("""
            select r from CrossProgrammeReview r join fetch r.application a join fetch a.candidate
            join fetch a.callStudyProgram csp join fetch csp.studyProgram
            order by r.reviewedAt desc, r.id desc
            """)
    List<CrossProgrammeReview> findAllForDisplay();

    @Query("""
            select distinct r from CrossProgrammeReview r left join fetch r.courses
            where r.application.id = :applicationId order by r.reviewedAt desc, r.id desc
            """)
    List<CrossProgrammeReview> findForApplication(@Param("applicationId") Long applicationId);
}
