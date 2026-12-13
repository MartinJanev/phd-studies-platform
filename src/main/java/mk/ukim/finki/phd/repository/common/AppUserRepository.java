package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByUsernameIgnoreCase(String username);

    /** The accounts of these candidates (at most one each, V9). */
    List<AppUser> findByCandidateIdIn(Collection<Long> candidateIds);

    /** The accounts of these mentors (at most one each, V11). */
    List<AppUser> findByMentorIdIn(Collection<Long> mentorIds);

    List<AppUser> findByRoleAndActiveTrueOrderByFullName(String role);

    /** The account a mentor acts through, if they have one (V11). */
    Optional<AppUser> findByMentorId(Long mentorId);

    /** Active staff accounts: who may sit on an Art. 42 commission, as V77's member guard decides it. */
    @Query("""
           select u from AppUser u where u.active = true and u.role <> 'CANDIDATE' and u.role <> 'SYSTEM_ADMIN'
             and u.canActAsAnyRole = false
           order by u.role, u.fullName
           """)
    List<AppUser> findActiveStaff();

    /**
     * The accounts that can be given a study programme: those whose role is programme-scoped
     * (V36). Native, because {@code actor_role} is a lookup table with no entity.
     */
    @Query(value = """
           SELECT u.* FROM app_user u
           JOIN actor_role r ON r.code = u.role
           WHERE r.programme_scoped
           ORDER BY u.full_name, u.username
           """, nativeQuery = true)
    List<AppUser> findProgrammeScopedUsers();
}
