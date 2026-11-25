package mk.ukim.finki.phd.repository.admission;

import mk.ukim.finki.phd.model.admission.ApplicationDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ApplicationDocumentRepository extends JpaRepository<ApplicationDocument, Long> {

    List<ApplicationDocument> findByApplicationIdOrderByUploadedAtDesc(Long applicationId);
}
