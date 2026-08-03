package mk.ukim.finki.phd.repository;

import mk.ukim.finki.phd.model.CallStudyProgram;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CallStudyProgramRepository extends JpaRepository<CallStudyProgram, Long> {

    List<CallStudyProgram> findByCallId(Long callId);

    Optional<CallStudyProgram> findByCallIdAndStudyProgramId(Long callId, Long studyProgramId);
}
