package com.krikbuzzlive.websocket;

import com.krikbuzzlive.service.MatchWebSocketBroadcaster;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;

@Component
public class MatchWebSocketHandler extends TextWebSocketHandler {

    private final MatchWebSocketBroadcaster broadcaster;

    public MatchWebSocketHandler(MatchWebSocketBroadcaster broadcaster) {
        this.broadcaster = broadcaster;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String matchId = String.valueOf(session.getAttributes().getOrDefault(MatchHandshakeInterceptor.ATTR_MATCH_ID, "demo"));
        int since = (int) session.getAttributes().getOrDefault(MatchHandshakeInterceptor.ATTR_SINCE, 0);
        broadcaster.registerAndReplay(session, matchId, since);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws IOException {
        if ("ping".equalsIgnoreCase(message.getPayload().trim())) {
            session.sendMessage(new TextMessage("{\"type\":\"pong\"}"));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        broadcaster.unregister(session);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        broadcaster.unregister(session);
    }
}
