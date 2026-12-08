package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.Professor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProfessorRepository extends JpaRepository<Professor, Long> {

    List<Professor> findByActiveTrueOrderByLastNameAscFirstNameAsc();

    /** The elaborate identifies a person by name, not by an id or an email. */
    Optional<Professor> findByFirstNameAndLastName(String firstName, String lastName);
}
