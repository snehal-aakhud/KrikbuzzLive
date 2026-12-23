package com.krikbuzzlive;

import com.krikbuzzlive.config.AppProperties;
import com.krikbuzzlive.entity.Role;
import com.krikbuzzlive.entity.User;
import com.krikbuzzlive.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private AppProperties propsWithSecret(String secret) {
        AppProperties props = new AppProperties();
        props.getJwt().setSecret(secret);
        props.getJwt().setExpirationMs(60_000L);
        return props;
    }

    private MockEnvironment envWithProfiles(String... profiles) {
        MockEnvironment env = new MockEnvironment();
        if (profiles.length > 0) {
            env.setActiveProfiles(profiles);
        }
        return env;
    }

    private User sampleUser() {
        return new User("fan@example.com", "Aarav", "bcrypt-hash-placeholder", Role.FAN);
    }

    @Test
    void missingSecretFailsStartupInDefaultAndProdProfiles() {
        AppProperties props = propsWithSecret(null);

        IllegalStateException defaultEx = assertThrows(
            IllegalStateException.class,
            () -> new JwtService(props, envWithProfiles())
        );
        assertTrue(defaultEx.getMessage().contains("JWT_SECRET"));

        IllegalStateException prodEx = assertThrows(
            IllegalStateException.class,
            () -> new JwtService(props, envWithProfiles("prod"))
        );
        assertTrue(prodEx.getMessage().contains("JWT_SECRET"));
    }

    @Test
    void blankSecretFailsStartupInNonTestProfiles() {
        AppProperties props = propsWithSecret("    \t  ");

        IllegalStateException ex = assertThrows(
            IllegalStateException.class,
            () -> new JwtService(props, envWithProfiles("production"))
        );
        assertTrue(ex.getMessage().contains("JWT_SECRET"));
    }

    @Test
    void secretShorterThan32BytesIsRejectedWithoutExposingValue() {
        String shortSecret = "too-short-secret-12345"; // 22 bytes
        assertTrue(shortSecret.getBytes(StandardCharsets.UTF_8).length < 32);

        AppProperties props = propsWithSecret(shortSecret);

        IllegalStateException prodEx = assertThrows(
            IllegalStateException.class,
            () -> new JwtService(props, envWithProfiles("prod"))
        );
        assertTrue(prodEx.getMessage().contains("32 bytes"));
        assertFalse(prodEx.getMessage().contains(shortSecret), "Exception must never expose the secret value");

        // Short secrets are also rejected under the test profile.
        IllegalStateException testEx = assertThrows(
            IllegalStateException.class,
            () -> new JwtService(props, envWithProfiles("test"))
        );
        assertTrue(testEx.getMessage().contains("32 bytes"));
        assertFalse(testEx.getMessage().contains(shortSecret));
    }

    @Test
    void validPersistentSecretWorksAcrossServiceRestarts() {
        String secret = "a-very-strong-persistent-test-secret-key-at-least-32-bytes";
        assertTrue(secret.getBytes(StandardCharsets.UTF_8).length >= 32);

        JwtService instanceBeforeRestart = new JwtService(propsWithSecret(secret), envWithProfiles("prod"));
        String token = instanceBeforeRestart.generateToken(sampleUser());

        // Simulate a backend restart with the same persistent JWT_SECRET
        JwtService instanceAfterRestart = new JwtService(propsWithSecret(secret), envWithProfiles("prod"));
        assertTrue(instanceAfterRestart.isTokenValid(token));
        assertEquals("fan@example.com", instanceAfterRestart.extractEmail(token));

        // Token must fail validation under a different secret
        JwtService differentSecret = new JwtService(
            propsWithSecret("another-completely-different-secret-key-32-bytes-min"),
            envWithProfiles("prod")
        );
        assertFalse(differentSecret.isTokenValid(token));
    }

    @Test
    void testProfileAllowsBlankOrConfiguredValidSecret() {
        // Blank secret remains usable under the test profile
        JwtService blankInTest = new JwtService(propsWithSecret(""), envWithProfiles("test"));
        String token1 = blankInTest.generateToken(sampleUser());
        assertTrue(blankInTest.isTokenValid(token1));
        assertEquals("fan@example.com", blankInTest.extractEmail(token1));

        // Configured valid 32+ byte secret also works under the test profile
        JwtService configuredInTest = new JwtService(
            propsWithSecret("test-jwt-secret-key-must-be-at-least-32-bytes-long-for-hs256"),
            envWithProfiles("test")
        );
        String token2 = configuredInTest.generateToken(sampleUser());
        assertTrue(configuredInTest.isTokenValid(token2));
        assertEquals("fan@example.com", configuredInTest.extractEmail(token2));
    }
}
