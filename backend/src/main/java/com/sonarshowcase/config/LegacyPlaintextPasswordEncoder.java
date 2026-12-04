package com.sonarshowcase.config;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Legacy password encoder used only as the fallback "match" strategy inside the
 * {@link org.springframework.security.crypto.password.DelegatingPasswordEncoder} configured in
 * {@link SecurityConfig}.
 *
 * <p>Context: this demo's {@code DataInitializer} seeds users with legacy, unprefixed plaintext
 * passwords (e.g. {@code admin123}) directly in the {@code password} column — there is no
 * {id} prefix such as {@code {bcrypt}} on those rows. Spring Security's
 * {@code DelegatingPasswordEncoder} normally rejects unprefixed stored values. To let the existing
 * seed data keep working without a migration step (out of scope for this fix — the plaintext
 * storage itself is a separate, already-documented SEC finding in {@code User}/{@code DataInitializer}),
 * this class is registered as the delegating encoder's "default encoder for matches", which is
 * consulted only when a stored password has no recognized {id} prefix.
 *
 * <p>Security properties that are preserved:
 * <ul>
 *   <li>{@link #matches(CharSequence, String)} always performs one throwaway BCrypt verification
 *       against a precomputed dummy hash before comparing, so the legacy path costs roughly the same
 *       as the BCrypt check {@code DaoAuthenticationProvider} runs for unknown usernames. This keeps
 *       response timing from revealing whether a username exists. The comparison itself uses
 *       {@link MessageDigest#isEqual(byte[], byte[])} (constant-time, no early exit), and the method
 *       safely returns {@code false} (never throws) when either password is {@code null} or the
 *       stored password is empty.</li>
 *   <li>{@link #encode(CharSequence)} never produces a new plaintext credential: it delegates to
 *       BCrypt, so any password written out via this encoder (e.g. a password change flow) is
 *       properly hashed going forward. Only pre-existing legacy rows are compared in plaintext.</li>
 * </ul>
 */
public class LegacyPlaintextPasswordEncoder implements PasswordEncoder {

    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();

    /**
     * Precomputed BCrypt hash used only to equalize the cost of {@link #matches} with the
     * BCrypt-based user-not-found path; its match result is always discarded.
     */
    private final String timingEqualizerHash = bcrypt.encode("legacy-timing-equalizer");

    @Override
    public String encode(CharSequence rawPassword) {
        // Never write new plaintext passwords — always hash going forward.
        return bcrypt.encode(rawPassword);
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        // Always pay one BCrypt verification so legacy-plaintext users are not distinguishable by
        // response time from unknown users (whose dummy check is BCrypt) or from {bcrypt} users.
        bcrypt.matches(rawPassword == null ? "" : rawPassword, timingEqualizerHash);
        if (rawPassword == null || encodedPassword == null || encodedPassword.isEmpty()) {
            return false;
        }
        byte[] a = rawPassword.toString().getBytes(StandardCharsets.UTF_8);
        byte[] b = encodedPassword.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(a, b);
    }
}
