package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.NotificationOutbox;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox, Long> {

    /** Every mail these rows of one table caused, with its recipient: the coordinator's view (A42.8f). */
    @Query("""
           SELECT m FROM NotificationOutbox m
           JOIN FETCH m.recipient
           WHERE m.sourceType = :sourceType AND m.sourceId IN :sourceIds
           ORDER BY m.id
           """)
    List<NotificationOutbox> findBySource(String sourceType, Collection<Long> sourceIds);

    /**
     * The next mail due at {@code now}, locked until the transaction ends (A42.8d). A row another
     * dispatcher holds is skipped, not waited for. Native, because SKIP LOCKED is PostgreSQL's
     * and a JPA lock would hide it behind a magic timeout value.
     */
    @Query(nativeQuery = true, value = """
            SELECT * FROM notification_outbox
             WHERE status = 'PENDING' AND next_attempt_at <= :now
             ORDER BY next_attempt_at, id
             LIMIT 1
               FOR UPDATE SKIP LOCKED
            """)
    Optional<NotificationOutbox> lockNextDue(Instant now);
}
