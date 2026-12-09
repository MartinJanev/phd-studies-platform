package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.CallStatusChange;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface CallStatusChangeRepository extends JpaRepository<CallStatusChange, Long> {

    /** Newest first, with the конкурс fetched — the admin screen names it (open-in-view is off). */
    @Query("select s from CallStatusChange s join fetch s.call order by s.changedAt desc, s.id desc")
    List<CallStatusChange> findAllForDisplay();

    List<CallStatusChange> findByCallIdOrderByIdAsc(Long callId);
}
