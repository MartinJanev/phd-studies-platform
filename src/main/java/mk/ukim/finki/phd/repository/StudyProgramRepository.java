package mk.ukim.finki.phd.repository;

import mk.ukim.finki.phd.model.StudyProgram;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StudyProgramRepository extends JpaRepository<StudyProgram, Long> {

    Optional<StudyProgram> findByCode(String code);
}
