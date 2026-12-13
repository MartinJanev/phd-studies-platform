package mk.ukim.finki.phd.repository.activities;

import mk.ukim.finki.phd.model.activities.ActivitySubmissionDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ActivitySubmissionDocumentRepository extends JpaRepository<ActivitySubmissionDocument, Long> {

    /** Newest first within each type. */
    List<ActivitySubmissionDocument> findBySubmissionIdOrderByDocumentTypeAscVersionDesc(Long submissionId);

    /** The document types a submission of this kind takes, in display order (V62). */
    @Query(value = """
            SELECT code FROM activity_document_type WHERE kind IS NULL OR kind = :kind ORDER BY sort_order
            """, nativeQuery = true)
    List<String> typesFor(@Param("kind") String kind);
}
