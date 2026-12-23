package com.krikbuzzlive.security;

import com.krikbuzzlive.config.AppProperties;
import com.krikbuzzlive.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {

    public static final int MIN_SECRET_BYTES = 32;

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);

    private final SecretKey signingKey;
    private final long expirationMs;

    @Autowired
    public JwtService(AppProperties properties, Environment environment) {
        String configuredSecret = properties.getJwt().getSecret();
        this.expirationMs = properties.getJwt().getExpirationMs();

        boolean isTestProfile = environment != null && environment.acceptsProfiles(Profiles.of("test"));
        byte[] keyBytes;

        if (configuredSecret == null || configuredSecret.isBlank()) {
            if (!isTestProfile) {
                throw new IllegalStateException(
                    "JWT_SECRET environment variable must be configured and non-blank outside the 'test' profile."
                );
            }
            log.info("Test profile active with no JWT_SECRET configured; generating CSPRNG key for tests only.");
            keyBytes = new byte[MIN_SECRET_BYTES];
            new SecureRandom().nextBytes(keyBytes);
        } else {
            byte[] raw = configuredSecret.getBytes(StandardCharsets.UTF_8);
            if (raw.length < MIN_SECRET_BYTES) {
                throw new IllegalStateException(
                    "JWT_SECRET must be at least " + MIN_SECRET_BYTES + " bytes (256 bits) for HS256 signing."
                );
            }
            keyBytes = raw;
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
    }

    public String generateToken(User user) {
        Instant now = Instant.now();
        Instant expiry = now.plusMillis(expirationMs);

        return Jwts.builder()
            .subject(user.getEmail())
            .claim("uid", user.getId())
            .claim("name", user.getName())
            .claim("role", user.getRole().name())
            .issuedAt(Date.from(now))
            .expiration(Date.from(expiry))
            .signWith(signingKey)
            .compact();
    }

    public String extractEmail(String token) {
        return parseClaims(token).getSubject();
    }

    public boolean isTokenValid(String token) {
        try {
            Claims claims = parseClaims(token);
            return claims.getExpiration() != null && claims.getExpiration().after(new Date());
        } catch (Exception ex) {
            return false;
        }
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
            .verifyWith(signingKey)
            .build()
            .parseSignedClaims(token)
            .getPayload();
    }
}
