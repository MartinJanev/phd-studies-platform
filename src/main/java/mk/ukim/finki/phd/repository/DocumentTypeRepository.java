package mk.ukim.finki.phd.repository;

import mk.ukim.finki.phd.model.DocumentType;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentTypeRepository extends JpaRepository<DocumentType, String> {
}
