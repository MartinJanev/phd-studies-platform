package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.InAppNotice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InAppNoticeRepository extends JpaRepository<InAppNotice, Long> {

    /** One account's notices, newest first: the bell. */
    List<InAppNotice> findByRecipientIdOrderByCreatedAtDescIdDesc(Long recipientUserId);

    long countByRecipientIdAndReadAtIsNull(Long recipientUserId);
}
