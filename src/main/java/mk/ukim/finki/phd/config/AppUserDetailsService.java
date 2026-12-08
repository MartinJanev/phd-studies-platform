package mk.ukim.finki.phd.config;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Loads a user for authentication. The user's workflow role becomes a Spring Security
 * authority named {@code ROLE_<ActorRole>} — so the same vocabulary (CANDIDATE,
 * SP_COUNCIL, …) runs through login, the URL rules, and the database transition guard.
 */
@Service
public class AppUserDetailsService implements UserDetailsService {

    private final AppUserRepository users;

    public AppUserDetailsService(AppUserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        AppUser user = users.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new UsernameNotFoundException("no user " + username));

        // An account allowed to switch roles gets every role's authority, so the URL rules
        // let it reach each area. Which role it ACTS as per transition is decided by
        // ActingRole and still validated by the database guard.
        List<SimpleGrantedAuthority> authorities =
                Boolean.TRUE.equals(user.getCanActAsAnyRole())
                        ? java.util.Arrays.stream(mk.ukim.finki.phd.model.enumerations.ActorRole.values())
                                .map(r -> new SimpleGrantedAuthority("ROLE_" + r.name()))
                                .toList()
                        : List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole()));

        return User.withUsername(user.getUsername())
                .password(user.getPasswordHash())
                .authorities(authorities)
                .disabled(!Boolean.TRUE.equals(user.getActive()))
                .build();
    }
}
