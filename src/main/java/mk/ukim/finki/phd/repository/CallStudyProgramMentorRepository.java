package mk.ukim.finki.phd.repository;

import mk.ukim.finki.phd.model.CallStudyProgramMentor;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface CallStudyProgramMentorRepository
        extends JpaRepository<CallStudyProgramMentor, CallStudyProgramMentor.Key> {

    /**
     * Accredited mentors for a конкурс/programme, with the mentor fetched for display.
     * A candidate may only propose from this list — Art. 20(3) ties admission to the free
     * places of accredited mentors, and the V3 capacity trigger refuses anyone else.
     */
    @Query("""
           SELECT cspm FROM CallStudyProgramMentor cspm
           JOIN FETCH cspm.mentor m
           WHERE cspm.callStudyProgramId = :callStudyProgramId
           ORDER BY m.lastName, m.firstName
           """)
    List<CallStudyProgramMentor> findAccreditedFor(Long callStudyProgramId);
}
