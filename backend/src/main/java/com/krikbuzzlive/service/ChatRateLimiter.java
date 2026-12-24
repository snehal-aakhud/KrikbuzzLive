package com.krikbuzzlive.service;

import com.krikbuzzlive.config.AppProperties;
import com.krikbuzzlive.exception.RateLimitException;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class ChatRateLimiter {

    private static final int PRUNE_THRESHOLD = 256;
    private static final int MAX_TRACKED_USERS = 2000;

    private final int maxMessages;
    private final long windowMs;
    private final ConcurrentHashMap<Long, Deque<Long>> userTimestamps = new ConcurrentHashMap<>();
    private final AtomicInteger opsSincePrune = new AtomicInteger(0);

    public ChatRateLimiter(AppProperties properties) {
        this.maxMessages = properties.getChat().getMaxMessagesPerWindow();
        this.windowMs = properties.getChat().getWindowSeconds() * 1000L;
    }

    public void checkAndRecord(Long userId) {
        long now = System.currentTimeMillis();
        if (userTimestamps.size() >= PRUNE_THRESHOLD && opsSincePrune.incrementAndGet() >= 32) {
            pruneExpiredUsers(now);
            opsSincePrune.set(0);
        }
        if (userTimestamps.size() >= MAX_TRACKED_USERS && !userTimestamps.containsKey(userId)) {
            pruneExpiredUsers(now);
            if (userTimestamps.size() >= MAX_TRACKED_USERS) {
                // Hard safety cap: drop an arbitrary stale entry if still full
                Iterator<Long> it = userTimestamps.keySet().iterator();
                if (it.hasNext()) {
                    userTimestamps.remove(it.next());
                }
            }
        }

        Deque<Long> timestamps = userTimestamps.computeIfAbsent(userId, k -> new ArrayDeque<>());

        synchronized (timestamps) {
            pruneDeque(timestamps, now);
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

    public void pruneExpiredUsers(long now) {
        for (Map.Entry<Long, Deque<Long>> entry : userTimestamps.entrySet()) {
            Deque<Long> dq = entry.getValue();
            boolean empty;
            synchronized (dq) {
                pruneDeque(dq, now);
                empty = dq.isEmpty();
            }
            if (empty) {
                userTimestamps.remove(entry.getKey(), dq);
            }
        }
    }

    public int getTrackedUserCount() {
        return userTimestamps.size();
    }

    public void reset() {
        userTimestamps.clear();
        opsSincePrune.set(0);
    }

    private void pruneDeque(Deque<Long> timestamps, long now) {
        while (!timestamps.isEmpty() && (now - timestamps.peekFirst()) >= windowMs) {
            timestamps.pollFirst();
        }
    }
}
