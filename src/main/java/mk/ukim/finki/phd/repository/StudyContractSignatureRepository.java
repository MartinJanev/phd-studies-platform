package mk.ukim.finki.phd.repository;

import mk.ukim.finki.phd.model.StudyContractSignature;
import mk.ukim.finki.phd.model.StudyContractSignatureId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StudyContractSignatureRepository
        extends JpaRepository<StudyContractSignature, StudyContractSignatureId> {

    List<StudyContractSignature> findByStudyContractIdOrderBySignedAtAsc(Long studyContractId);

    boolean existsByIdStudyContractIdAndIdSignatoryRole(Long studyContractId, String signatoryRole);

    long countByStudyContractId(Long studyContractId);
}
