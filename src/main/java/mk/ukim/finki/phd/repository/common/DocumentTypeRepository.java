package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.DocumentType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DocumentTypeRepository extends JpaRepository<DocumentType, String> {

    /** In the order the Art. 25 list uses — see V14. */
    List<DocumentType> findAllByOrderBySortOrderAsc();
}
