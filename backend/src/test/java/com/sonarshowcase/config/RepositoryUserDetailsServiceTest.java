package com.sonarshowcase.config;

import com.sonarshowcase.model.User;
import com.sonarshowcase.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link RepositoryUserDetailsService}'s role/active mapping, independent of the
 * web layer.
 */
class RepositoryUserDetailsServiceTest {

    @Test
    void loadsActiveAdminWithUppercasedRoleAuthority() {
        UserRepository repo = mock(UserRepository.class);
        User admin = new User();
        admin.setUsername("admin");
        admin.setPassword("admin123");
        admin.setRole("admin"); // lower case on purpose — must be uppercased
        admin.setActive(true);
        when(repo.findByUsername("admin")).thenReturn(Optional.of(admin));

        RepositoryUserDetailsService service = new RepositoryUserDetailsService(repo);
        UserDetails details = service.loadUserByUsername("admin");

        assertEquals("admin", details.getUsername());
        assertTrue(details.isEnabled());
        assertTrue(details.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN")));
    }

    @Test
    void defaultsToRoleUserWhenRoleIsNull() {
        UserRepository repo = mock(UserRepository.class);
        User user = new User();
        user.setUsername("john.doe");
        user.setPassword("password123");
        user.setRole(null);
        user.setActive(true);
        when(repo.findByUsername("john.doe")).thenReturn(Optional.of(user));

        UserDetails details = new RepositoryUserDetailsService(repo).loadUserByUsername("john.doe");

        assertTrue(details.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_USER")));
    }

    @Test
    void disablesUserOnlyWhenActiveIsExplicitlyFalse() {
        UserRepository repo = mock(UserRepository.class);
        User disabled = new User();
        disabled.setUsername("bob.wilson");
        disabled.setPassword("password123");
        disabled.setRole("USER");
        disabled.setActive(false);
        when(repo.findByUsername("bob.wilson")).thenReturn(Optional.of(disabled));

        UserDetails details = new RepositoryUserDetailsService(repo).loadUserByUsername("bob.wilson");

        assertFalse(details.isEnabled());
    }

    @Test
    void treatsNullActiveAsEnabled() {
        UserRepository repo = mock(UserRepository.class);
        User user = new User();
        user.setUsername("no.active.flag");
        user.setPassword("x");
        user.setRole("USER");
        user.setActive(null);
        when(repo.findByUsername("no.active.flag")).thenReturn(Optional.of(user));

        UserDetails details = new RepositoryUserDetailsService(repo).loadUserByUsername("no.active.flag");

        assertTrue(details.isEnabled());
    }

    @Test
    void throwsUsernameNotFoundExceptionWhenMissing() {
        UserRepository repo = mock(UserRepository.class);
        when(repo.findByUsername("ghost")).thenReturn(Optional.empty());

        RepositoryUserDetailsService service = new RepositoryUserDetailsService(repo);
        assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername("ghost"));
    }
}
