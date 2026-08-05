package mk.ukim.finki.phd.repository;

import mk.ukim.finki.phd.model.ApplicationDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ApplicationDocumentRepository extends JpaRepository<ApplicationDocument, Long> {

    List<ApplicationDocument> findByApplicationIdOrderByUploadedAtDesc(Long applicationId);
}
