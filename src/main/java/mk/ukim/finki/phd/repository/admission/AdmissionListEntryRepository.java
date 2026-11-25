package mk.ukim.finki.phd.repository.admission;

import mk.ukim.finki.phd.model.admission.AdmissionListEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;

public interface AdmissionListEntryRepository extends JpaRepository<AdmissionListEntry, Long> {
    List<AdmissionListEntry> findByAdmissionListId(Long admissionListId);

    /**
     * Entries with their application already fetched. The board screen renders
     * {@code entry.application.applicationCode}, and with {@code open-in-view=false} the
     * session is gone by then — a lazy proxy here is a white-label error, not a slow page.
     *
     * <p>Ordered the way V7's {@code published_admission_list} view orders the public list,
     * so the screen and the publication agree.
     */
    @Query("""
           SELECT e FROM AdmissionListEntry e
           JOIN FETCH e.application a
           WHERE e.admissionList.id = :admissionListId
           ORDER BY e.rank NULLS LAST, a.applicationCode
           """)
    List<AdmissionListEntry> findByAdmissionListIdForDisplay(Long admissionListId);
}
