package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.InAppNotice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface InAppNoticeRepository extends JpaRepository<InAppNotice, Long> {

    /** One account's notices, newest first: the bell. */
    List<InAppNotice> findByRecipientIdOrderByCreatedAtDescIdDesc(Long recipientUserId);

    long countByRecipientIdAndReadAtIsNull(Long recipientUserId);

    /**
     * The accounts that were told {@code template} about row {@code sourceId} of {@code sourceType}:
     * every notified account has exactly one notice, mailed or not (NotificationService).
     */
    @Query(value = """
            SELECT DISTINCT recipient_user_id FROM in_app_notice
             WHERE template = :template AND source_type = :sourceType AND source_id = :sourceId
             ORDER BY recipient_user_id
            """, nativeQuery = true)
    List<Long> findRecipientUserIds(@Param("template") String template, @Param("sourceType") String sourceType,
                                    @Param("sourceId") Long sourceId);
}
