package com.sonarshowcase.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Establishes the authentication layer for the backend's {@code /api/v1} surface.
 *
 * <p>Finding addressed: "No authentication layer protects the API surface" — previously there was
 * no {@link SecurityFilterChain} at all, so every {@code /api/v1/**} endpoint (user data, orders,
 * activity logs, files, etc.) was reachable by any anonymous client because Spring Security was not
 * even on the classpath.
 *
 * <p>Policy implemented here (default-deny):
 * <ul>
 *   <li>Only a small, explicit allow-list is public: the login endpoint, the health check, the
 *       OpenAPI/Swagger documentation, the {@code /error} dispatch, and the React single-page-app
 *       shell/static assets served by {@link com.sonarshowcase.controller.SpaController} — all
 *       restricted to {@code GET}/{@code HEAD} and explicitly excluded from {@code /api/**}.</li>
 *   <li>Every other request — in particular every other {@code /api/**} endpoint — requires a
 *       successfully authenticated principal ({@code anyRequest().authenticated()} is the final,
 *       catch-all rule).</li>
 *   <li>Authentication is performed via HTTP Basic against {@link RepositoryUserDetailsService}
 *       (backed by the existing {@code UserRepository}), with
 *       {@link SessionCreationPolicy#STATELESS} sessions, so a {@code SecurityContext}/principal is
 *       established from the credentials of every single request rather than relying on a
 *       server-side session.</li>
 * </ul>
 *
 * <p>Intentionally out of scope for this fix (tracked separately / already-flagged demo
 * vulnerabilities, left untouched): the hand-rolled, deliberately broken JWT issuing/verification in
 * {@link com.sonarshowcase.controller.AuthController}, the plaintext password storage seeded by
 * {@code DataInitializer} (see {@link LegacyPlaintextPasswordEncoder} for how it is accommodated
 * without masking the finding or exposing a new vulnerability), the wildcard CORS policy in
 * {@link WebConfig}, and the SQL/LDAP injection endpoints. The {@code AuthController.login}
 * endpoint is intentionally kept public (as recommended by the fix guidance for "login,
 * registration") — it does not grant access to the real HTTP Basic principal and the vulnerable JWT
 * it returns is not honored by this filter chain.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /**
     * Matches the same non-API, non-static GET/HEAD routes that
     * {@link com.sonarshowcase.controller.SpaController} forwards to {@code index.html}, so the
     * React app shell keeps loading for anonymous visitors while every {@code /api/**} path stays
     * behind authentication. Implemented as a small predicate instead of Spring's path-pattern
     * syntax because the SPA controller's negative-lookahead path variable
     * ({@code ^(?!api|static|assets|favicon\.ico).*$}) cannot be expressed as a Security
     * {@code requestMatchers(String...)} pattern.
     */
    private static final RequestMatcher SPA_SHELL_MATCHER = request -> {
        String method = request.getMethod();
        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            return false;
        }
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        String path = (contextPath != null && uri.startsWith(contextPath))
                ? uri.substring(contextPath.length())
                : uri;
        if (path.isEmpty()) {
            path = "/";
        }
        return !path.startsWith("/api")
                && !path.startsWith("/static")
                && !path.startsWith("/assets")
                && !path.startsWith("/actuator")
                && !path.startsWith("/v3/api-docs")
                && !path.startsWith("/swagger-ui")
                && !"/favicon.ico".equals(path);
    };

    /**
     * Default-deny authentication/authorization rules for the servlet filter chain.
     *
     * @param http the {@link HttpSecurity} builder provided by Spring Security
     * @return the configured {@link SecurityFilterChain}
     * @throws Exception if the {@link HttpSecurity} DSL fails to build
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                // Explicit public allow-list — keep this list small and intentional.
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/health").permitAll()
                // Everything else under /api/** requires authentication.
                .requestMatchers("/api/**").authenticated()
                // Let error dispatches render their real status instead of a 401/redirect.
                .requestMatchers(new AntPathRequestMatcher("/error")).permitAll()
                // OpenAPI / Swagger documentation.
                .requestMatchers(
                        new AntPathRequestMatcher("/v3/api-docs/**"),
                        new AntPathRequestMatcher("/swagger-ui/**"),
                        new AntPathRequestMatcher("/swagger-ui.html"))
                    .permitAll()
                // React SPA shell + static assets (GET/HEAD only, never /api/**).
                .requestMatchers(HttpMethod.GET, "/assets/**", "/static/**", "/favicon.ico").permitAll()
                .requestMatchers(HttpMethod.HEAD, "/assets/**", "/static/**", "/favicon.ico").permitAll()
                .requestMatchers(SPA_SHELL_MATCHER).permitAll()
                // Default deny: anything not explicitly permitted above requires authentication.
                .anyRequest().authenticated()
            )
            // Stateless HTTP Basic: a principal/SecurityContext is established from the
            // Authorization header on every request instead of a server-side session.
            .httpBasic(org.springframework.security.config.Customizer.withDefaults())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            // CSRF protection is for cookie/session-based browser clients; this API is stateless
            // (no session cookie is ever issued — SessionCreationPolicy.STATELESS above) and is
            // authenticated via the Authorization header on every request, which is not subject to
            // cross-site request forgery. Disabling CSRF here does not reintroduce the session-based
            // CSRF vulnerability class.
            .csrf(csrf -> csrf.disable());

        return http.build();
    }

    /**
     * Delegating password encoder: encodes new/changed passwords with BCrypt, and also accepts the
     * {@code {bcrypt}}-prefixed format for matching. Stored passwords with no recognized {id} prefix
     * (the legacy plaintext seed data from {@code DataInitializer}) fall back to
     * {@link LegacyPlaintextPasswordEncoder}, which performs a constant-time comparison and never
     * itself produces new plaintext credentials.
     *
     * @return the configured {@link PasswordEncoder}
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        org.springframework.security.crypto.password.DelegatingPasswordEncoder delegating =
                (org.springframework.security.crypto.password.DelegatingPasswordEncoder)
                        PasswordEncoderFactories.createDelegatingPasswordEncoder();
        delegating.setDefaultPasswordEncoderForMatches(new LegacyPlaintextPasswordEncoder());
        return delegating;
    }
}
