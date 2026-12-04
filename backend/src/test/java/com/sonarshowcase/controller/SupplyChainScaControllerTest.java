package com.sonarshowcase.controller;

import com.sonarshowcase.config.RepositoryUserDetailsService;
import com.sonarshowcase.config.SecurityConfig;
import com.sonarshowcase.model.User;
import com.sonarshowcase.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Slice test for {@link SupplyChainScaController} — uses a benign payload only (no JNDI strings).
 *
 * <p>With the authentication layer added in {@link SecurityConfig} (fix for
 * "No authentication layer protects the API surface"), {@code /api/v1/sca-demo/log4j-echo} now
 * requires an authenticated principal, so these tests import the real security configuration and
 * authenticate via HTTP Basic against a mocked {@link UserRepository}. Anonymous, wrong-password,
 * and inactive-account cases are covered explicitly to demonstrate the default-deny behavior.
 */
@WebMvcTest(controllers = SupplyChainScaController.class)
@Import({SecurityConfig.class, RepositoryUserDetailsService.class})
class SupplyChainScaControllerTest {

    private static final String USERNAME = "demo.user";
    private static final String PASSWORD = "correct-horse";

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

        org.mockito.Mockito.when(userRepository.findByUsername(USERNAME))
                .thenReturn(Optional.of(user));
        org.mockito.Mockito.when(userRepository.findByUsername(org.mockito.ArgumentMatchers.argThat(
                        name -> name != null && !name.equals(USERNAME))))
                .thenReturn(Optional.empty());
    }

    @Test
    void log4jEchoAcceptsBenignPlainTextWhenAuthenticated() throws Exception {
        mockMvc.perform(
                        post("/api/v1/sca-demo/log4j-echo")
                                .with(httpBasic(USERNAME, PASSWORD))
                                .contentType(MediaType.TEXT_PLAIN)
                                .content("hello"))
                .andExpect(status().isOk())
                .andExpect(content().string("logged"));
    }

    @Test
    void log4jEchoEmptyBodyReturnsOkWhenAuthenticated() throws Exception {
        mockMvc.perform(
                        post("/api/v1/sca-demo/log4j-echo")
                                .with(httpBasic(USERNAME, PASSWORD))
                                .contentType(MediaType.TEXT_PLAIN))
                .andExpect(status().isOk())
                .andExpect(content().string("logged"));
    }

    @Test
    void log4jEchoRejectsAnonymousRequest() throws Exception {
        mockMvc.perform(
                        post("/api/v1/sca-demo/log4j-echo")
                                .contentType(MediaType.TEXT_PLAIN)
                                .content("hello"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void log4jEchoRejectsWrongPassword() throws Exception {
        mockMvc.perform(
                        post("/api/v1/sca-demo/log4j-echo")
                                .with(httpBasic(USERNAME, "not-the-password"))
                                .contentType(MediaType.TEXT_PLAIN)
                                .content("hello"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void log4jEchoRejectsInactiveUser() throws Exception {
        User inactive = new User();
        inactive.setUsername("inactive.user");
        inactive.setPassword("{bcrypt}" + new BCryptPasswordEncoder().encode(PASSWORD));
        inactive.setRole("USER");
        inactive.setActive(false);
        org.mockito.Mockito.when(userRepository.findByUsername("inactive.user"))
                .thenReturn(Optional.of(inactive));

        mockMvc.perform(
                        post("/api/v1/sca-demo/log4j-echo")
                                .with(httpBasic("inactive.user", PASSWORD))
                                .contentType(MediaType.TEXT_PLAIN)
                                .content("hello"))
                .andExpect(status().isUnauthorized());
    }
}
