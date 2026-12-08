package mk.ukim.finki.phd.repository.admission;

import mk.ukim.finki.phd.model.admission.AppealDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface AppealDocumentRepository extends JpaRepository<AppealDocument, Long> {

    List<AppealDocument> findByAppealIdOrderByUploadedAtDesc(Long appealId);

    /**
     * How many прилози each приговор carries, as {@code [appealId, count]} pairs — one
     * query for the whole inbox rather than a count per row.
     */
    @Query("SELECT d.appeal.id, count(d) FROM AppealDocument d GROUP BY d.appeal.id")
    List<Object[]> countPerAppeal();
}
