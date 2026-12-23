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
import org.springframework.stereotype.Service;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.Executor;

@Service
public class MatchWebSocketBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(MatchWebSocketBroadcaster.class);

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
            List<Delivery> missed = deliveryRepository.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(matchId, safeSince);

            synchronized (client.lock) {
                for (Delivery delivery : missed) {
                    if (delivery.getSeq() > client.lastSentSeq) {
                        String json = serializeBallEvent(DeliveryDto.from(delivery), null, true);
                        sendRaw(client, json);
                        client.lastSentSeq = delivery.getSeq();
                    }
                }

                // Drain buffered live events strictly in ascending order, skipping duplicates.
                client.liveBuffer.sort(Comparator.comparingInt(e -> e.seq));
                for (PendingBallEvent event : client.liveBuffer) {
                    if (event.seq > client.lastSentSeq) {
                        sendRaw(client, event.json);
                        client.lastSentSeq = event.seq;
                    }
                }
                client.liveBuffer.clear();
                client.replaying = false;
            }
            log.debug("WS session {} subscribed to match {} (since={}, replayed={})",
                client.id, matchId, safeSince, missed.size());
        } catch (Exception ex) {
            log.warn("Failed during WS replay for session {}: {}", client.id, ex.getMessage());
            unregister(rawSession);
        }
    }

    public void unregister(WebSocketSession rawSession) {
        ClientSession client = sessionsById.remove(rawSession.getId());
        if (client != null) {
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
            wsBroadcastExecutor.execute(() -> deliverBallToClient(client, seq, json));
        }
    }

    public void broadcastCommentary(String matchId, int seq, String commentary, String commentarySource) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "commentary");
        payload.put("matchId", matchId);
        payload.put("seq", seq);
        payload.put("commentary", commentary);
        payload.put("commentarySource", commentarySource);
        broadcastGeneric(matchId, payload);
    }

    public void broadcastChat(ChatMessageDto message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "chat");
        payload.put("matchId", message.matchId());
        payload.put("message", message);
        broadcastGeneric(message.matchId(), payload);
    }

    public void broadcastLeaderboard(String matchId, List<LeaderboardEntryDto> leaderboard, int scoredOver, int actualRuns, String actualBucket) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "leaderboard");
        payload.put("matchId", matchId);
        payload.put("scoredOver", scoredOver);
        payload.put("actualRuns", actualRuns);
        payload.put("actualBucket", actualBucket);
        payload.put("leaderboard", leaderboard);
        broadcastGeneric(matchId, payload);
    }

    public int getConnectedClientCount() {
        return sessionsById.size();
    }

    private void deliverBallToClient(ClientSession client, int seq, String json) {
        if (!client.session.isOpen()) {
            unregister(client.session);
            return;
        }
        synchronized (client.lock) {
            if (client.replaying) {
                client.liveBuffer.add(new PendingBallEvent(seq, json));
                return;
            }
            if (seq > client.lastSentSeq) {
                sendRaw(client, json);
                client.lastSentSeq = seq;
            }
        }
    }

    private void broadcastGeneric(String matchId, Map<String, Object> payload) {
        CopyOnWriteArraySet<ClientSession> room = rooms.get(matchId);
        if (room == null || room.isEmpty()) {
            return;
        }
        String json = toJson(payload);
        for (ClientSession client : room) {
            wsBroadcastExecutor.execute(() -> {
                if (!client.session.isOpen()) {
                    unregister(client.session);
                    return;
                }
                synchronized (client.lock) {
                    sendRaw(client, json);
                }
            });
        }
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

    private void sendRaw(ClientSession client, String json) {
        if (!client.session.isOpen()) {
            return;
        }
        try {
            client.session.sendMessage(new TextMessage(json));
        } catch (IOException | IllegalStateException ex) {
            log.debug("Closing unreachable WS session {}: {}", client.id, ex.getMessage());
            try {
                client.session.close();
            } catch (IOException ignored) {}
            unregister(client.session);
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
        boolean replaying = true;
        int lastSentSeq;

        ClientSession(String id, String matchId, WebSocketSession session, int initialSince) {
            this.id = id;
            this.matchId = matchId;
            this.session = session;
            this.lastSentSeq = initialSince;
        }
    }
}
