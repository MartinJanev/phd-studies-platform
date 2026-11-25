package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.Mentor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MentorRepository extends JpaRepository<Mentor, Long> {
    List<Mentor> findByActiveTrue();
}
