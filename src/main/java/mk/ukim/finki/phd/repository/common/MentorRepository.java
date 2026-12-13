package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.Mentor;
import mk.ukim.finki.phd.model.common.Professor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MentorRepository extends JpaRepository<Mentor, Long> {
    List<Mentor> findByActiveTrue();

    Optional<Mentor> findByProfessor(Professor professor);
}
