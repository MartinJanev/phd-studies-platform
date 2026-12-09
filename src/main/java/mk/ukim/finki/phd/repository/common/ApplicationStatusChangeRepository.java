package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.ApplicationStatusChange;
import org.springframework.data.repository.Repository;

import java.util.List;

/**
 * Read-only: extends the bare {@link Repository}, so there is no {@code save} or
 * {@code delete} to call. The audit trail is written by the V2 trigger alone.
 */
public interface ApplicationStatusChangeRepository extends Repository<ApplicationStatusChange, Long> {

    /** Oldest first; id breaks the tie between steps made in one transaction (same now()). */
    List<ApplicationStatusChange> findByApplicationIdOrderByChangedAtAscIdAsc(Long applicationId);
}
