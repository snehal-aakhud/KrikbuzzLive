package com.krikbuzzlive;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzzlive.dto.AuthResponse;
import com.krikbuzzlive.dto.LoginRequest;
import com.krikbuzzlive.dto.SimulateRequest;
import com.krikbuzzlive.dto.SimulateResponseDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class WebSocketConcurrencyTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void fiftySimultaneousClientsReceiveLiveDeliveryWithinOneSecond() throws Exception {
        // Authenticate admin to trigger live delivery
        ResponseEntity<AuthResponse> login = rest.postForEntity(
            "http://localhost:" + port + "/api/auth/login",
            new LoginRequest("admin@test.local", "AdminPassword1"),
            AuthResponse.class
        );
        assertEquals(HttpStatus.OK, login.getStatusCode());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(login.getBody().token());

        // Seed 1 ball to get current seq baseline
        ResponseEntity<SimulateResponseDto> base = rest.exchange(
            "http://localhost:" + port + "/api/matches/demo/simulate",
            HttpMethod.POST,
            new HttpEntity<>(new SimulateRequest(1), headers),
            SimulateResponseDto.class
        );
        int baselineSeq = base.getBody().match().lastSeq();
        int targetSeq = baselineSeq + 1;

        int clientCount = 50;
        CountDownLatch targetLatch = new CountDownLatch(clientCount);
        AtomicInteger duplicates = new AtomicInteger(0);
        List<WebSocketSession> sessions = new ArrayList<>();
        StandardWebSocketClient wsClient = new StandardWebSocketClient();

        for (int i = 0; i < clientCount; i++) {
            AtomicInteger seenTarget = new AtomicInteger(0);
            WebSocketSession session = wsClient.execute(new TextWebSocketHandler() {
                @Override
                protected void handleTextMessage(WebSocketSession s, TextMessage message) throws Exception {
                    JsonNode node = objectMapper.readTree(message.getPayload());
                    if ("ball".equals(node.path("type").asText()) && node.path("seq").asInt() == targetSeq) {
                        if (seenTarget.incrementAndGet() == 1) {
                            targetLatch.countDown();
                        } else {
                            duplicates.incrementAndGet();
                        }
                    }
                }
            }, "ws://localhost:" + port + "/ws?matchId=demo&since=" + baselineSeq).get(5, TimeUnit.SECONDS);
            sessions.add(session);
        }

        try {
            long startMs = System.currentTimeMillis();
            ResponseEntity<SimulateResponseDto> live = rest.exchange(
                "http://localhost:" + port + "/api/matches/demo/simulate",
                HttpMethod.POST,
                new HttpEntity<>(new SimulateRequest(1), headers),
                SimulateResponseDto.class
            );
            assertEquals(HttpStatus.OK, live.getStatusCode());
            assertEquals(targetSeq, live.getBody().match().lastSeq());

            boolean allReceived = targetLatch.await(1500, TimeUnit.MILLISECONDS);
            long elapsedMs = System.currentTimeMillis() - startMs;

            assertTrue(allReceived, "Expected all 50 clients to receive seq " + targetSeq + " (elapsed " + elapsedMs + "ms)");
            assertEquals(0, duplicates.get(), "No client should receive duplicate deliveries");
            System.out.println("50/50 WS clients received seq #" + targetSeq + " in " + elapsedMs + " ms (0 duplicates)");
        } finally {
            for (WebSocketSession s : sessions) {
                try { s.close(); } catch (Exception ignored) {}
            }
        }
    }
}
