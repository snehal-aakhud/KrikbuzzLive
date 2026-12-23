package com.krikbuzzlive.service;

import com.krikbuzzlive.config.AppProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.LongSupplier;

/**
 * Shared thread-safe rate limiter across ALL Groq features:
 *  - HIGH priority: chat moderation & Ask the Match (user-triggered)
 *  - LOW priority: ball-by-ball AI commentary (throttled + reserves headroom for HIGH)
 *
 * Also tracks a global cooldown window populated from HTTP 429 Retry-After headers
 * so background commentary and interactive calls never hammer Groq continuously.
 */
@Service
public class GroqRateLimiter {

    public enum Priority {
        HIGH, // Ask the Match & chat moderation
        LOW   // Background ball commentary
    }

    private static final long WINDOW_MS = 60_000L;

    private final int maxRequestsPerMinute;
    private final int reservedInteractiveSlots;
    private final long commentaryMinIntervalMs;
    private final long maxCooldownMs;
    private final LongSupplier clockMs;

    private final Deque<Long> requestTimestamps = new ArrayDeque<>();
    private long lastCommentaryAtMs = Long.MIN_VALUE;
    private long cooldownUntilMs = 0L;

    @Autowired
    public GroqRateLimiter(AppProperties properties) {
        this(properties.getGroq(), System::currentTimeMillis);
    }

    public GroqRateLimiter(AppProperties.Groq groq, LongSupplier clockMs) {
        this.maxRequestsPerMinute = Math.max(1, groq.getMaxRequestsPerMinute());
        this.reservedInteractiveSlots = Math.max(0,
            Math.min(groq.getReservedInteractiveSlots(), this.maxRequestsPerMinute - 1));
        this.commentaryMinIntervalMs = Math.max(0L, groq.getCommentaryMinIntervalMs());
        this.maxCooldownMs = Math.max(1000L, groq.getMaxCooldownMs());
        this.clockMs = clockMs;
    }

    /**
     * Attempts to reserve one shared Groq API slot according to priority, sliding 60s window,
     * commentary throttle interval, and global HTTP 429 cooldown.
     */
    public synchronized AcquireResult tryAcquire(Priority priority) {
        long now = clockMs.getAsLong();
        pruneExpired(now);

        if (now < cooldownUntilMs) {
            return AcquireResult.denied("COOLDOWN_ACTIVE", cooldownUntilMs - now);
        }

        if (priority == Priority.LOW) {
            // Reserve headroom so user-triggered Ask the Match and chat moderation always have capacity.
            int lowCap = Math.max(1, maxRequestsPerMinute - reservedInteractiveSlots);
            if (requestTimestamps.size() >= lowCap) {
                return AcquireResult.denied("RESERVED_FOR_INTERACTIVE", millisUntilSlotAvailable(now, lowCap));
            }
            if (lastCommentaryAtMs != Long.MIN_VALUE && (now - lastCommentaryAtMs) < commentaryMinIntervalMs) {
                long wait = commentaryMinIntervalMs - (now - lastCommentaryAtMs);
                return AcquireResult.denied("COMMENTARY_THROTTLED", wait);
            }
            requestTimestamps.addLast(now);
            lastCommentaryAtMs = now;
            return AcquireResult.granted();
        }

        // HIGH priority: may use the entire RPM allowance.
        if (requestTimestamps.size() >= maxRequestsPerMinute) {
            return AcquireResult.denied("RPM_LIMIT_REACHED", millisUntilSlotAvailable(now, maxRequestsPerMinute));
        }
        requestTimestamps.addLast(now);
        return AcquireResult.granted();
    }

    /**
     * Activates a shared cooldown across all Groq features after an HTTP 429 response.
     */
    public synchronized void recordRateLimited(long retryAfterMs) {
        long now = clockMs.getAsLong();
        long clamped = Math.max(1L, Math.min(retryAfterMs, maxCooldownMs));
        long target = now + clamped;
        if (target > cooldownUntilMs) {
            cooldownUntilMs = target;
        }
    }

    public synchronized long getRemainingCooldownMs() {
        long remaining = cooldownUntilMs - clockMs.getAsLong();
        return Math.max(0L, remaining);
    }

    public synchronized int getCurrentWindowCount() {
        pruneExpired(clockMs.getAsLong());
        return requestTimestamps.size();
    }

    public synchronized void reset() {
        requestTimestamps.clear();
        lastCommentaryAtMs = Long.MIN_VALUE;
        cooldownUntilMs = 0L;
    }

    /**
     * Parses HTTP Retry-After header (supports integer seconds or RFC 1123 HTTP-date).
     * Returns empty if missing or unparseable.
     */
    public static java.util.OptionalLong parseRetryAfterMillis(String headerValue, long nowMs) {
        if (headerValue == null || headerValue.isBlank()) {
            return java.util.OptionalLong.empty();
        }
        String trimmed = headerValue.trim();
        try {
            double seconds = Double.parseDouble(trimmed);
            if (seconds < 0 || Double.isNaN(seconds) || Double.isInfinite(seconds)) {
                return java.util.OptionalLong.empty();
            }
            return java.util.OptionalLong.of((long) Math.ceil(seconds * 1000.0));
        } catch (NumberFormatException ignored) {
            // Try RFC 1123 HTTP-date format
        }
        try {
            Instant retryAt = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            long delta = Math.max(0L, retryAt.toEpochMilli() - nowMs);
            return java.util.OptionalLong.of(delta);
        } catch (Exception ignored) {
            return java.util.OptionalLong.empty();
        }
    }

    private void pruneExpired(long now) {
        while (!requestTimestamps.isEmpty() && (now - requestTimestamps.peekFirst()) >= WINDOW_MS) {
            requestTimestamps.pollFirst();
        }
    }

    private long millisUntilSlotAvailable(long now, int limit) {
        if (requestTimestamps.size() < limit || requestTimestamps.isEmpty()) {
            return 0L;
        }
        long oldest = requestTimestamps.peekFirst();
        return Math.max(1L, WINDOW_MS - (now - oldest));
    }

    public record AcquireResult(boolean allowed, String reason, long retryAfterMs) {
        public static AcquireResult granted() {
            return new AcquireResult(true, null, 0L);
        }

        public static AcquireResult denied(String reason, long retryAfterMs) {
            return new AcquireResult(false, reason, retryAfterMs);
        }
    }
}
