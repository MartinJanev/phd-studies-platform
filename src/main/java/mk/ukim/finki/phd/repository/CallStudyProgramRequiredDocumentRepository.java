package mk.ukim.finki.phd.repository;

import mk.ukim.finki.phd.model.CallStudyProgramRequiredDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CallStudyProgramRequiredDocumentRepository
        extends JpaRepository<CallStudyProgramRequiredDocument, CallStudyProgramRequiredDocument.Key> {

    List<CallStudyProgramRequiredDocument> findByCallStudyProgramId(Long callStudyProgramId);
}
