package mk.ukim.finki.phd.repository.activities;

import mk.ukim.finki.phd.model.activities.Commission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CommissionRepository extends JpaRepository<Commission, Long> {

    @Query("""
            select c from Commission c left join fetch c.proposedBy left join fetch c.approvedBy
            where c.submission.id = :submissionId
            """)
    Optional<Commission> findBySubmissionId(@Param("submissionId") Long submissionId);

    @Query("select c from Commission c where c.submission.id in :submissionIds")
    List<Commission> findBySubmissionIds(@Param("submissionIds") List<Long> submissionIds);

    /** The statuses {@code role} may move this commission to next: the edge rows, read as the guard reads them. */
    @Query(value = """
            SELECT t.to_status FROM commission_allowed_transition t
              JOIN commission c ON c.status = t.from_status
              JOIN activity_submission s ON s.id = c.submission_id
              JOIN activity_definition d ON d.id = s.definition_id
              JOIN commission_status st ON st.code = t.to_status
             WHERE c.id = :id AND t.actor_role = :role AND t.kind = d.kind
             ORDER BY st.sort_order
            """, nativeQuery = true)
    List<String> nextStatuses(@Param("id") Long commissionId, @Param("role") String role);

    /**
     * Whether {@code role} composes this kind of commission: it has an edge out of DRAFT. The
     * edges are open question #9's encoding, so the screens follow them rather than naming roles.
     */
    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM commission_allowed_transition t
                            WHERE t.from_status = 'DRAFT' AND t.actor_role = :role AND t.kind = :kind)
            """, nativeQuery = true)
    boolean composes(@Param("role") String role, @Param("kind") String kind);

    /** V73: what the commission still lacks, as codes; empty when complete. */
    @Query(value = "SELECT i FROM commission_composition_issues(:id) AS i", nativeQuery = true)
    List<String> compositionIssues(@Param("id") Long commissionId);
}
