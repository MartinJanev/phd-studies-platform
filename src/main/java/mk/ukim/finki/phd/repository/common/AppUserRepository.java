package mk.ukim.finki.phd.repository.common;

import mk.ukim.finki.phd.model.common.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByUsernameIgnoreCase(String username);

    List<AppUser> findByRoleAndActiveTrueOrderByFullName(String role);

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
