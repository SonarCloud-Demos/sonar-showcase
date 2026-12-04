package com.sonarshowcase.config;

import com.sonarshowcase.controller.AuthController;
import com.sonarshowcase.controller.HealthController;
import com.sonarshowcase.model.User;
import com.sonarshowcase.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies the default-deny {@link SecurityFilterChain} configured in {@link SecurityConfig}:
 * <ul>
 *   <li>the explicit public allow-list (health check, login) stays reachable anonymously;</li>
 *   <li>every other {@code /api/v1} endpoint (e.g. {@code /api/v1/info},
 *       {@code /api/v1/auth/verify}) is default-denied to anonymous callers with 401;</li>
 *   <li>a request authenticated with valid HTTP Basic credentials against the real
 *       {@link RepositoryUserDetailsService} successfully establishes a principal and reaches the
 *       controller.</li>
 * </ul>
 *
 * <p>{@link HealthController} and {@link AuthController} are used as the controllers under test
 * because they have no extra collaborators to mock (unlike most other controllers, which bypass the
 * service layer and talk directly to {@code EntityManager}/repositories — a separate, already
 * flagged demo issue, left untouched here).
 */
@WebMvcTest(controllers = {HealthController.class, AuthController.class})
@Import({SecurityConfig.class, RepositoryUserDetailsService.class})
class SecurityConfigTest {

    private static final String USERNAME = "secure.tester";
    private static final String PASSWORD = "s3cret-password!";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserRepository userRepository;

    @BeforeEach
    void setUpUser() {
        User user = new User();
        user.setUsername(USERNAME);
        // "{bcrypt}" prefix routes DelegatingPasswordEncoder#matches to BCrypt rather than the
        // legacy plaintext fallback used for unprefixed rows (see SecurityConfig#passwordEncoder).
        user.setPassword("{bcrypt}" + new BCryptPasswordEncoder().encode(PASSWORD));
        user.setRole("USER");
        user.setActive(true);

        when(userRepository.findByUsername(anyString())).thenAnswer(invocation -> {
            String requested = invocation.getArgument(0);
            return USERNAME.equals(requested) ? Optional.of(user) : Optional.empty();
        });
    }

    @Test
    void healthCheckIsPublic() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk());
    }

    @Test
    void loginEndpointIsPublicForAnonymousCallers() throws Exception {
        // The security chain must let anonymous callers reach the login handler. Note: the build
        // does not compile with "-parameters" (pre-existing, unrelated), so the handler's unnamed
        // @RequestParam binding may fail inside the DispatcherServlet; that failure can only happen
        // after the request has passed the SecurityFilterChain, which is what this test asserts.
        try {
            int statusCode = mockMvc.perform(post("/api/v1/auth/login")
                            .param("username", "someone")
                            .param("password", "whatever"))
                    .andReturn().getResponse().getStatus();
            org.junit.jupiter.api.Assertions.assertNotEquals(401, statusCode);
            org.junit.jupiter.api.Assertions.assertNotEquals(403, statusCode);
        } catch (jakarta.servlet.ServletException reachedHandler) {
            org.junit.jupiter.api.Assertions.assertTrue(
                    reachedHandler.getMessage().startsWith("Request processing failed"),
                    "Request should have been dispatched to the controller");
        }
    }

    @Test
    void infoEndpointDeniesAnonymousAccessByDefault() throws Exception {
        mockMvc.perform(get("/api/v1/info"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authVerifyEndpointDeniesAnonymousAccessByDefault() throws Exception {
        mockMvc.perform(get("/api/v1/auth/verify").header("Authorization", "Bearer x.y.z"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void infoEndpointAllowsAuthenticatedUserAndEstablishesPrincipal() throws Exception {
        mockMvc.perform(get("/api/v1/info").with(httpBasic(USERNAME, PASSWORD)))
                .andExpect(status().isOk());
    }

    @Test
    void infoEndpointRejectsWrongPassword() throws Exception {
        mockMvc.perform(get("/api/v1/info").with(httpBasic(USERNAME, "wrong-password")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void infoEndpointRejectsUnknownUser() throws Exception {
        mockMvc.perform(get("/api/v1/info").with(httpBasic("nobody", PASSWORD)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void infoEndpointRejectsInactiveUser() throws Exception {
        User inactive = new User();
        inactive.setUsername("disabled.user");
        inactive.setPassword("{bcrypt}" + new BCryptPasswordEncoder().encode(PASSWORD));
        inactive.setRole("USER");
        inactive.setActive(false);
        when(userRepository.findByUsername("disabled.user")).thenReturn(Optional.of(inactive));

        mockMvc.perform(get("/api/v1/info").with(httpBasic("disabled.user", PASSWORD)))
                .andExpect(status().isUnauthorized());
    }
}
