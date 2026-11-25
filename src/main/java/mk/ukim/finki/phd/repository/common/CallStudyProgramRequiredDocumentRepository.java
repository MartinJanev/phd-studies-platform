package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.CallStudyProgramRequiredDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CallStudyProgramRequiredDocumentRepository
        extends JpaRepository<CallStudyProgramRequiredDocument, CallStudyProgramRequiredDocument.Key> {

    List<CallStudyProgramRequiredDocument> findByCallStudyProgramId(Long callStudyProgramId);
}
