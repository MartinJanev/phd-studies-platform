package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.CallCorrection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface CallCorrectionRepository extends JpaRepository<CallCorrection, Long> {

    /** Newest first, with the конкурс fetched — the admin screen names it (open-in-view is off). */
    @Query("select c from CallCorrection c join fetch c.call order by c.correctedAt desc, c.id desc")
    List<CallCorrection> findAllForDisplay();
}
