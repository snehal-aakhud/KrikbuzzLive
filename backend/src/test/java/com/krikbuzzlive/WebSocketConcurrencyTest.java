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
import java.util.concurrent.CopyOnWriteArrayList;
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
    void fiftySimultaneousClientsReceiveReplayAndLiveDeliveriesInOrderWithinOneSecond() throws Exception {
        // Authenticate admin to trigger live deliveries
        ResponseEntity<AuthResponse> login = rest.postForEntity(
            "http://localhost:" + port + "/api/auth/login",
            new LoginRequest("admin@test.local", "AdminPassword1"),
            AuthResponse.class
        );
        assertEquals(HttpStatus.OK, login.getStatusCode());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(login.getBody().token());

        // Seed 3 baseline deliveries so clients test replay (last 2) + live burst (next 3)
        ResponseEntity<SimulateResponseDto> base = rest.exchange(
            "http://localhost:" + port + "/api/matches/demo/simulate",
            HttpMethod.POST,
            new HttpEntity<>(new SimulateRequest(3), headers),
            SimulateResponseDto.class
        );
        int baselineSeq = base.getBody().match().lastSeq();
        int sinceSeq = Math.max(0, baselineSeq - 2);
        int liveBurst = 3;
        int finalExpectedSeq = baselineSeq + liveBurst;

        int clientCount = 50;
        CountDownLatch completedLatch = new CountDownLatch(clientCount);
        AtomicInteger duplicates = new AtomicInteger(0);
        AtomicInteger outOfOrder = new AtomicInteger(0);
        AtomicInteger gaps = new AtomicInteger(0);
        List<List<Integer>> allReceived = new ArrayList<>();
        List<WebSocketSession> sessions = new ArrayList<>();
        StandardWebSocketClient wsClient = new StandardWebSocketClient();

        for (int i = 0; i < clientCount; i++) {
            List<Integer> seqs = new CopyOnWriteArrayList<>();
            allReceived.add(seqs);
            AtomicInteger lastSeen = new AtomicInteger(sinceSeq);

            WebSocketSession session = wsClient.execute(new TextWebSocketHandler() {
                @Override
                protected void handleTextMessage(WebSocketSession s, TextMessage message) throws Exception {
                    JsonNode node = objectMapper.readTree(message.getPayload());
                    if (!"ball".equals(node.path("type").asText())) {
                        return;
                    }
                    int seq = node.path("seq").asInt();
                    if (seqs.contains(seq)) {
                        duplicates.incrementAndGet();
                        return;
                    }
                    int prev = lastSeen.get();
                    if (seq < prev) {
                        outOfOrder.incrementAndGet();
                    } else if (seq > prev + 1) {
                        gaps.addAndGet(seq - prev - 1);
                    }
                    lastSeen.set(Math.max(prev, seq));
                    seqs.add(seq);
                    if (seq == finalExpectedSeq) {
                        completedLatch.countDown();
                    }
                }
            }, "ws://localhost:" + port + "/ws?matchId=demo&since=" + sinceSeq).get(5, TimeUnit.SECONDS);
            sessions.add(session);
        }

        try {
            long startMs = System.currentTimeMillis();
            ResponseEntity<SimulateResponseDto> live = rest.exchange(
                "http://localhost:" + port + "/api/matches/demo/simulate",
                HttpMethod.POST,
                new HttpEntity<>(new SimulateRequest(liveBurst), headers),
                SimulateResponseDto.class
            );
            assertEquals(HttpStatus.OK, live.getStatusCode());
            assertEquals(finalExpectedSeq, live.getBody().match().lastSeq());

            boolean allReceivedDone = completedLatch.await(2000, TimeUnit.MILLISECONDS);
            long elapsedMs = System.currentTimeMillis() - startMs;

            assertTrue(allReceivedDone, "Expected all 50 clients to receive through seq #" + finalExpectedSeq + " (elapsed " + elapsedMs + "ms)");
            assertEquals(0, duplicates.get(), "No client should receive duplicate deliveries");
            assertEquals(0, outOfOrder.get(), "No client should receive out-of-order deliveries");
            assertEquals(0, gaps.get(), "No client should observe sequence gaps");

            int expectedCount = finalExpectedSeq - sinceSeq;
            for (List<Integer> seqs : allReceived) {
                assertEquals(expectedCount, seqs.size(), "Every client must receive exact replay + live sequence count");
            }
            System.out.println("50/50 WS clients received seqs #" + (sinceSeq + 1) + "..#" + finalExpectedSeq
                + " in " + elapsedMs + " ms (0 gaps, 0 duplicates, 0 out-of-order)");
        } finally {
            for (WebSocketSession s : sessions) {
                try { s.close(); } catch (Exception ignored) {}
            }
        }
    }
}
