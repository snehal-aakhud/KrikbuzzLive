package com.krikbuzzlive.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzzlive.dto.ChatMessageDto;
import com.krikbuzzlive.dto.DeliveryDto;
import com.krikbuzzlive.dto.LeaderboardEntryDto;
import com.krikbuzzlive.dto.MatchSummaryDto;
import com.krikbuzzlive.entity.Delivery;
import com.krikbuzzlive.repository.DeliveryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Race-safe WebSocket broadcaster supporting gap-free replay + live handoff:
 * 1. Registers client with replaying=true BEFORE querying PostgreSQL.
 * 2. Replays all seq > since in ascending order.
 * 3. Drains buffered live events strictly in ascending order, skipping duplicates.
 * 4. During live streaming, serializes outbound delivery per client via a FIFO queue
 *    and detects/heals any out-of-order seq gap (lastSentSeq + 1 .. seq - 1) from PostgreSQL.
 */
@Service
public class MatchWebSocketBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(MatchWebSocketBroadcaster.class);
    private static final int MAX_REPLAY_BALLS = 200;
    private static final int MAX_CLIENT_QUEUE_SIZE = 200;
    private static final int MAX_CLIENT_GENERIC_QUEUE_SIZE = 100;

    private final ObjectMapper objectMapper;
    private final DeliveryRepository deliveryRepository;
    private final Executor wsBroadcastExecutor;

    private final ConcurrentHashMap<String, CopyOnWriteArraySet<ClientSession>> rooms = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ClientSession> sessionsById = new ConcurrentHashMap<>();

    public MatchWebSocketBroadcaster(
        ObjectMapper objectMapper,
        DeliveryRepository deliveryRepository,
        @Qualifier("wsBroadcastExecutor") Executor wsBroadcastExecutor
    ) {
        this.objectMapper = objectMapper;
        this.deliveryRepository = deliveryRepository;
        this.wsBroadcastExecutor = wsBroadcastExecutor;
    }

    public void registerAndReplay(WebSocketSession rawSession, String matchId, int sinceSeq) {
        int safeSince = Math.max(0, sinceSeq);
        WebSocketSession decorated = new ConcurrentWebSocketSessionDecorator(rawSession, 2000, 128 * 1024);
        ClientSession client = new ClientSession(rawSession.getId(), matchId, decorated, safeSince);

        // Register BEFORE querying DB so any live ball committing concurrently enters liveBuffer.
        sessionsById.put(client.id, client);
        rooms.computeIfAbsent(matchId, k -> new CopyOnWriteArraySet<>()).add(client);

        try {
            // Bound replay to the most recent MAX_REPLAY_BALLS deliveries so a client connecting
            // with since=0 on a long-running match cannot spike JVM heap usage.
            List<Delivery> missed = new ArrayList<>(
                deliveryRepository.findByMatchIdAndSeqGreaterThanOrderBySeqDesc(
                    matchId, safeSince, PageRequest.of(0, MAX_REPLAY_BALLS))
            );
            Collections.reverse(missed);

            synchronized (client.lock) {
                for (Delivery delivery : missed) {
                    if (delivery.getSeq() > client.lastSentSeq) {
                        String json = serializeBallEvent(DeliveryDto.from(delivery), null, true);
                        if (!sendRaw(client, json)) {
                            return;
                        }
                        client.lastSentSeq = delivery.getSeq();
                    }
                }

                // Drain buffered live events strictly in ascending order, skipping duplicates.
                client.liveBuffer.sort(Comparator.comparingInt(e -> e.seq));
                for (PendingBallEvent event : client.liveBuffer) {
                    if (event.seq > client.lastSentSeq) {
                        if (!fillGapIfNeeded(client, event.seq)) {
                            return;
                        }
                        if (!sendRaw(client, event.json)) {
                            return;
                        }
                        client.lastSentSeq = event.seq;
                    }
                }
                client.liveBuffer.clear();
                client.replaying = false;
            }
            // Drain any non-ball messages queued while replaying
            scheduleOutboundDrain(client);
            log.debug("WS session {} subscribed to match {} (since={}, replayed={})",
                client.id, matchId, safeSince, missed.size());
        } catch (Exception ex) {
            log.warn("Failed during WS replay for session {}: {}", client.id, ex.getMessage());
            unregister(rawSession);
        }
    }

    public void unregister(WebSocketSession rawSession) {
        if (rawSession == null) return;
        ClientSession client = sessionsById.remove(rawSession.getId());
        if (client != null) {
            client.inboundBalls.clear();
            client.inboundGeneric.clear();
            synchronized (client.lock) {
                client.liveBuffer.clear();
            }
            CopyOnWriteArraySet<ClientSession> room = rooms.get(client.matchId);
            if (room != null) {
                room.remove(client);
                if (room.isEmpty()) {
                    rooms.remove(client.matchId, room);
                }
            }
        }
    }

    public void broadcastBall(DeliveryDto ball, MatchSummaryDto match) {
        CopyOnWriteArraySet<ClientSession> room = rooms.get(ball.matchId());
        if (room == null || room.isEmpty()) {
            return;
        }
        String json = serializeBallEvent(ball, match, false);
        int seq = ball.seq();

        for (ClientSession client : room) {
            if (!client.session.isOpen()) {
                unregister(client.session);
                continue;
            }
            if (client.inboundBalls.size() >= MAX_CLIENT_QUEUE_SIZE) {
                log.debug("Disconnecting slow WS client {} (ball queue full)", client.id);
                closeAndUnregister(client);
                continue;
            }
            client.inboundBalls.add(new PendingBallEvent(seq, json));
            scheduleOutboundDrain(client);
        }
    }

    public void broadcastCommentary(String matchId, int seq, String commentary, String commentarySource) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "commentary");
        payload.put("matchId", matchId);
        payload.put("seq", seq);
        payload.put("commentary", commentary);
        payload.put("commentarySource", commentarySource);
        enqueueGeneric(matchId, payload);
    }

    public void broadcastChat(ChatMessageDto message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "chat");
        payload.put("matchId", message.matchId());
        payload.put("message", message);
        enqueueGeneric(message.matchId(), payload);
    }

    public void broadcastLeaderboard(String matchId, List<LeaderboardEntryDto> leaderboard, int scoredOver, int actualRuns, String actualBucket) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "leaderboard");
        payload.put("matchId", matchId);
        payload.put("scoredOver", scoredOver);
        payload.put("actualRuns", actualRuns);
        payload.put("actualBucket", actualBucket);
        payload.put("leaderboard", leaderboard);
        enqueueGeneric(matchId, payload);
    }

    public int getConnectedClientCount() {
        return sessionsById.size();
    }

    private void enqueueGeneric(String matchId, Map<String, Object> payload) {
        CopyOnWriteArraySet<ClientSession> room = rooms.get(matchId);
        if (room == null || room.isEmpty()) {
            return;
        }
        String json = toJson(payload);
        for (ClientSession client : room) {
            if (!client.session.isOpen()) {
                unregister(client.session);
                continue;
            }
            if (client.inboundGeneric.size() >= MAX_CLIENT_GENERIC_QUEUE_SIZE) {
                log.debug("Disconnecting slow WS client {} (generic queue full)", client.id);
                closeAndUnregister(client);
                continue;
            }
            client.inboundGeneric.add(json);
            scheduleOutboundDrain(client);
        }
    }

    private void scheduleOutboundDrain(ClientSession client) {
        if (!client.draining.compareAndSet(false, true)) {
            return;
        }
        wsBroadcastExecutor.execute(() -> drainClient(client));
    }

    private void drainClient(ClientSession client) {
        try {
            while (client.session.isOpen()) {
                boolean didWork = false;
                synchronized (client.lock) {
                    if (client.replaying) {
                        // Move balls into liveBuffer so replay phase drains them cleanly in order.
                        PendingBallEvent ball;
                        while ((ball = client.inboundBalls.poll()) != null) {
                            if (client.liveBuffer.size() < MAX_CLIENT_QUEUE_SIZE) {
                                client.liveBuffer.add(ball);
                            }
                        }
                        break;
                    }

                    // Collect & sort pending live balls in strict ascending seq order
                    List<PendingBallEvent> batch = null;
                    PendingBallEvent b;
                    while ((b = client.inboundBalls.poll()) != null) {
                        if (batch == null) batch = new ArrayList<>();
                        batch.add(b);
                    }
                    if (batch != null) {
                        didWork = true;
                        batch.sort(Comparator.comparingInt(e -> e.seq));
                        for (PendingBallEvent event : batch) {
                            if (event.seq <= client.lastSentSeq) {
                                continue;
                            }
                            if (!fillGapIfNeeded(client, event.seq)) {
                                return;
                            }
                            if (!sendRaw(client, event.json)) {
                                return;
                            }
                            client.lastSentSeq = event.seq;
                        }
                    }

                    String generic;
                    while ((generic = client.inboundGeneric.poll()) != null) {
                        didWork = true;
                        if (!sendRaw(client, generic)) {
                            return;
                        }
                    }
                }
                if (!didWork) {
                    break;
                }
            }
        } finally {
            client.draining.set(false);
            // Re-check queues after releasing flag to avoid missed wakeups
            if (client.session.isOpen() && !client.replaying
                && (!client.inboundBalls.isEmpty() || !client.inboundGeneric.isEmpty())) {
                scheduleOutboundDrain(client);
            }
        }
    }

    /**
     * If a concurrent commit caused seq > lastSentSeq + 1, load the missing committed rows
     * from PostgreSQL and transmit them in strict ascending order before sending targetSeq.
     */
    private boolean fillGapIfNeeded(ClientSession client, int targetSeq) {
        if (targetSeq <= client.lastSentSeq + 1) {
            return true;
        }
        List<Delivery> gap = deliveryRepository.findByMatchIdAndSeqGreaterThanAndSeqLessThanOrderBySeqAsc(
            client.matchId, client.lastSentSeq, targetSeq, PageRequest.of(0, MAX_REPLAY_BALLS));
        for (Delivery d : gap) {
            if (d.getSeq() > client.lastSentSeq) {
                String gapJson = serializeBallEvent(DeliveryDto.from(d), null, true);
                if (!sendRaw(client, gapJson)) {
                    return false;
                }
                client.lastSentSeq = d.getSeq();
            }
        }
        return true;
    }

    private void closeAndUnregister(ClientSession client) {
        try {
            if (client.session.isOpen()) {
                client.session.close();
            }
        } catch (IOException ignored) {}
        unregister(client.session);
    }

    private String serializeBallEvent(DeliveryDto ball, MatchSummaryDto match, boolean replayed) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "ball");
        payload.put("matchId", ball.matchId());
        payload.put("seq", ball.seq());
        payload.put("replayed", replayed);
        payload.put("ball", ball);
        if (match != null) {
            payload.put("match", match);
        }
        return toJson(payload);
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize WebSocket message", ex);
        }
    }

    private boolean sendRaw(ClientSession client, String json) {
        if (!client.session.isOpen()) {
            unregister(client.session);
            return false;
        }
        try {
            client.session.sendMessage(new TextMessage(json));
            return true;
        } catch (IOException | IllegalStateException ex) {
            log.debug("Closing unreachable WS session {}: {}", client.id, ex.getMessage());
            try {
                client.session.close();
            } catch (IOException ignored) {}
            unregister(client.session);
            return false;
        }
    }

    private static final class PendingBallEvent {
        final int seq;
        final String json;

        PendingBallEvent(int seq, String json) {
            this.seq = seq;
            this.json = json;
        }
    }

    private static final class ClientSession {
        final String id;
        final String matchId;
        final WebSocketSession session;
        final Object lock = new Object();
        final List<PendingBallEvent> liveBuffer = new ArrayList<>();
        final ConcurrentLinkedQueue<PendingBallEvent> inboundBalls = new ConcurrentLinkedQueue<>();
        final ConcurrentLinkedQueue<String> inboundGeneric = new ConcurrentLinkedQueue<>();
        final AtomicBoolean draining = new AtomicBoolean(false);
        volatile boolean replaying = true;
        int lastSentSeq;

        ClientSession(String id, String matchId, WebSocketSession session, int initialSince) {
            this.id = id;
            this.matchId = matchId;
            this.session = session;
            this.lastSentSeq = initialSince;
        }
    }
}
