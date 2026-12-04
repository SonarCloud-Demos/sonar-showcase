package com.sonarshowcase.config;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link LegacyPlaintextPasswordEncoder}: the fallback matcher used by
 * {@link SecurityConfig#passwordEncoder()} for legacy, unprefixed plaintext rows seeded by
 * {@code DataInitializer}.
 */
class LegacyPlaintextPasswordEncoderTest {

    private final LegacyPlaintextPasswordEncoder encoder = new LegacyPlaintextPasswordEncoder();

    @Test
    void matchesCorrectPlaintextPassword() {
        assertTrue(encoder.matches("admin123", "admin123"));
    }

    @Test
    void rejectsWrongPassword() {
        assertFalse(encoder.matches("wrong", "admin123"));
    }

    @Test
    void rejectsNullStoredPasswordWithoutThrowing() {
        assertFalse(encoder.matches("anything", null));
    }

    @Test
    void rejectsEmptyStoredPasswordWithoutThrowing() {
        assertFalse(encoder.matches("anything", ""));
    }

    @Test
    void rejectsNullRawPasswordWithoutThrowing() {
        assertFalse(encoder.matches(null, "admin123"));
    }

    @Test
    void encodeProducesBcryptHashNotPlaintext() {
        String encoded = encoder.encode("hunter2");
        assertTrue(encoded.startsWith("$2"), "expected a BCrypt hash, got: " + encoded);
        assertTrue(new BCryptPasswordEncoder().matches("hunter2", encoded));
    }
}
