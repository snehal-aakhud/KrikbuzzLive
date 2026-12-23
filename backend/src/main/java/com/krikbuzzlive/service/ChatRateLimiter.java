package com.krikbuzzlive.service;

import com.krikbuzzlive.config.AppProperties;
import com.krikbuzzlive.exception.RateLimitException;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ChatRateLimiter {

    private final int maxMessages;
    private final long windowMs;
    private final ConcurrentHashMap<Long, Deque<Long>> userTimestamps = new ConcurrentHashMap<>();

    public ChatRateLimiter(AppProperties properties) {
        this.maxMessages = properties.getChat().getMaxMessagesPerWindow();
        this.windowMs = properties.getChat().getWindowSeconds() * 1000L;
    }

    public void checkAndRecord(Long userId) {
        long now = System.currentTimeMillis();
        Deque<Long> timestamps = userTimestamps.computeIfAbsent(userId, k -> new ArrayDeque<>());

        synchronized (timestamps) {
            while (!timestamps.isEmpty() && (now - timestamps.peekFirst()) >= windowMs) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxMessages) {
                long oldest = timestamps.peekFirst() != null ? timestamps.peekFirst() : now;
                long retryAfterSec = Math.max(1, (long) Math.ceil((windowMs - (now - oldest)) / 1000.0));
                throw new RateLimitException(
                    "Rate limit exceeded: maximum " + maxMessages + " messages per " + (windowMs / 1000) + " seconds.",
                    retryAfterSec
                );
            }
            timestamps.addLast(now);
        }
    }

    public void reset() {
        userTimestamps.clear();
    }
}
