package mk.ukim.finki.phd.repository.activities;

import mk.ukim.finki.phd.model.activities.ActivityDefinition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ActivityDefinitionRepository extends JpaRepository<ActivityDefinition, Long> {

    @Query("""
            select d from ActivityDefinition d join fetch d.studyProgram p
            order by p.code, d.semester
            """)
    List<ActivityDefinition> findAllOrdered();

    List<ActivityDefinition> findByStudyProgramIdOrderBySemester(Long studyProgramId);
}
