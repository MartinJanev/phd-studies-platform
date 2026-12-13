package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.CallStudyProgramMentor;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface CallStudyProgramMentorRepository
        extends JpaRepository<CallStudyProgramMentor, CallStudyProgramMentor.Key> {

    /**
     * Accredited mentors for a конкурс/programme, with the mentor fetched for display.
     * A candidate may only propose from this list — Art. 20(3) ties admission to the free
     * places of accredited mentors, and the V3 capacity trigger refuses anyone else.
     */
    // The name lives on Professor since V22, so the fetch goes one hop further —
    // without fetching it too, rendering displayName() in the picker would trigger
    // a lazy load per row.
    @Query("""
           SELECT cspm FROM CallStudyProgramMentor cspm
           JOIN FETCH cspm.mentor m
           JOIN FETCH m.professor p
           WHERE cspm.callStudyProgramId = :callStudyProgramId
           ORDER BY p.lastName, p.firstName
           """)
    List<CallStudyProgramMentor> findAccreditedFor(Long callStudyProgramId);

    /**
     * The mentor's free places for this application, counted as the database guard counts them (per
     * person per конкурс, RC.20). Null when the mentor is not accredited on the programme.
     */
    @Query(value = """
           SELECT cspm.slots - mentor_places_taken(:callStudyProgramId, :mentorId, :applicationId)
             FROM call_study_program_mentor cspm
            WHERE cspm.call_study_program_id = :callStudyProgramId AND cspm.mentor_id = :mentorId
           """, nativeQuery = true)
    Integer freePlaces(Long callStudyProgramId, Long mentorId, Long applicationId);

    @Query(value = "SELECT mentor_places_taken(:callStudyProgramId, :mentorId, NULL)", nativeQuery = true)
    int occupiedPlaces(Long callStudyProgramId, Long mentorId);

    @Query(value = """
           SELECT min(cspm.slots)
             FROM call_study_program_mentor cspm
             JOIN call_study_program csp ON csp.id = cspm.call_study_program_id
            WHERE cspm.mentor_id = :mentorId
              AND csp.call_id = (SELECT call_id FROM call_study_program WHERE id = :callStudyProgramId)
           """, nativeQuery = true)
    Integer existingCallQuota(Long callStudyProgramId, Long mentorId);

    @Modifying
    @Query(value = """
           UPDATE call_study_program_mentor cspm SET slots = :slots
             FROM call_study_program csp
            WHERE csp.id = cspm.call_study_program_id AND cspm.mentor_id = :mentorId
              AND csp.call_id = (SELECT call_id FROM call_study_program WHERE id = :callStudyProgramId)
              AND cspm.slots <> :slots
           """, nativeQuery = true)
    int updateCallQuota(Long callStudyProgramId, Long mentorId, int slots);
}
