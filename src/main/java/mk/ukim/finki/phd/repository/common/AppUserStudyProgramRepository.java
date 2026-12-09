package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.AppUserStudyProgram;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface AppUserStudyProgramRepository extends JpaRepository<AppUserStudyProgram, Long> {

    /**
     * Whether a role is bound to a programme at all. Read from {@code actor_role} (V36)
     * rather than named in Java, so scoping another role is one UPDATE.
     */
    @Query(value = "SELECT programme_scoped FROM actor_role WHERE code = :roleCode", nativeQuery = true)
    Optional<Boolean> isProgrammeScoped(String roleCode);

    @Query("SELECT a.studyProgram.id FROM AppUserStudyProgram a WHERE a.appUser.id = :appUserId")
    Set<Long> findStudyProgramIdsByAppUserId(Long appUserId);

    Optional<AppUserStudyProgram> findByAppUserIdAndStudyProgramId(Long appUserId, Long studyProgramId);

    /** Every assignment with its programme fetched, for the admin screen (open-in-view is off). */
    @Query("""
           SELECT a FROM AppUserStudyProgram a
           JOIN FETCH a.studyProgram sp
           JOIN FETCH a.appUser
           ORDER BY sp.name
           """)
    List<AppUserStudyProgram> findAllForDisplay();
}
