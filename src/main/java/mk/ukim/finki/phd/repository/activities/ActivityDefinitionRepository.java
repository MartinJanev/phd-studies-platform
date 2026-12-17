package mk.ukim.finki.phd.repository.activities;

import mk.ukim.finki.phd.model.activities.ActivityDefinition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ActivityDefinitionRepository extends JpaRepository<ActivityDefinition, Long> {

    /** The five obligations every programme shares (V79), in semester order. */
    @Query("select d from ActivityDefinition d order by d.semester")
    List<ActivityDefinition> findAllOrdered();
}
