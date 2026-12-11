package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.NotificationOutbox;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox, Long> {

    /** Every mail one source caused, oldest first: the coordinator's view (A42.8f). */
    List<NotificationOutbox> findBySourceTypeAndSourceIdOrderById(String sourceType, Long sourceId);
}
