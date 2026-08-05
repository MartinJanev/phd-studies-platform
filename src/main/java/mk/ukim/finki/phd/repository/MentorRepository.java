package mk.ukim.finki.phd.repository;

import mk.ukim.finki.phd.model.Mentor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MentorRepository extends JpaRepository<Mentor, Long> {
    List<Mentor> findByActiveTrue();
}
