package com.sonarshowcase.config;

import com.sonarshowcase.model.User;
import com.sonarshowcase.repository.UserRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/**
 * Loads {@link UserDetails} for Spring Security's authentication manager from the existing
 * {@link UserRepository}, so HTTP Basic authentication establishes a real principal/SecurityContext
 * backed by the application's own user store (see {@link SecurityConfig}).
 */
@Service
public class RepositoryUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    public RepositoryUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));

        String role = user.getRole();
        String authority = "ROLE_" + (role == null || role.isBlank()
                ? "USER"
                : role.toUpperCase(Locale.ROOT));

        // Only treat an explicit `active == false` as disabled; null/true are treated as enabled,
        // matching DataInitializer's seed data where most users have active=true and one has
        // active=false (bob.wilson) to exercise the disabled-account path.
        boolean disabled = Boolean.FALSE.equals(user.getActive());

        return org.springframework.security.core.userdetails.User.builder()
                .username(user.getUsername())
                .password(user.getPassword())
                .authorities(List.of(new SimpleGrantedAuthority(authority)))
                .disabled(disabled)
                .build();
    }
}
