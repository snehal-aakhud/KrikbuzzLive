package com.krikbuzzlive;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzzlive.dto.*;
import com.krikbuzzlive.entity.Match;
import com.krikbuzzlive.repository.MatchRepository;
import com.krikbuzzlive.service.ChatRateLimiter;
import com.krikbuzzlive.service.PredictionService;
import org.junit.jupiter.api.BeforeEach;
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

import java.net.URI;
import java.util.*;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class KrikbuzzIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ChatRateLimiter chatRateLimiter;

    @Autowired
    private MatchRepository matchRepository;

    @Autowired
    private PredictionService predictionService;

    @BeforeEach
    void setUp() {
        chatRateLimiter.reset();
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private HttpHeaders bearerHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return headers;
    }

    private AuthResponse signupUniqueFan(String prefix) {
        String email = prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@fan.local";
        SignupRequest req = new SignupRequest(email, "CricketFan1", "Fan " + prefix);
        ResponseEntity<AuthResponse> resp = rest.postForEntity(url("/api/auth/signup"), req, AuthResponse.class);
        assertEquals(HttpStatus.CREATED, resp.getStatusCode());
        assertNotNull(resp.getBody());
        assertEquals("FAN", resp.getBody().user().role());
        return resp.getBody();
    }

    private String loginAdmin() {
        LoginRequest req = new LoginRequest("admin@test.local", "AdminPassword1");
        ResponseEntity<AuthResponse> resp = rest.postForEntity(url("/api/auth/login"), req, AuthResponse.class);
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        assertNotNull(resp.getBody());
        assertEquals("ADMIN", resp.getBody().user().role());
        return resp.getBody().token();
    }

    @Test
    void healthEndpointReturnsUp() {
        ResponseEntity<HealthResponseDto> resp = rest.getForEntity(url("/api/health"), HealthResponseDto.class);
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        assertNotNull(resp.getBody());
        assertEquals("UP", resp.getBody().status());
        assertEquals("UP", resp.getBody().database());
        assertTrue(resp.getBody().activeMatches() >= 1);
    }

    @Test
    void signupAlwaysAssignsFanAndValidatesPassword() {
        // Attempt privilege escalation via raw JSON
        String email = "hacker-" + UUID.randomUUID().toString().substring(0, 8) + "@test.local";
        String body = String.format(
            "{\"email\":\"%s\",\"password\":\"StrongPass1\",\"name\":\"Sneaky\",\"role\":\"ADMIN\"}", email);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<AuthResponse> resp = rest.postForEntity(url("/api/auth/signup"),
            new HttpEntity<>(body, headers), AuthResponse.class);
        assertEquals(HttpStatus.CREATED, resp.getStatusCode());
        assertEquals("FAN", resp.getBody().user().role());

        // Weak password rejected
        SignupRequest weak = new SignupRequest("weak-" + UUID.randomUUID() + "@test.local", "abc", "Weak");
        ResponseEntity<String> weakResp = rest.postForEntity(url("/api/auth/signup"), weak, String.class);
        assertEquals(HttpStatus.BAD_REQUEST, weakResp.getStatusCode());

        // Wrong login rejected
        LoginRequest badLogin = new LoginRequest(email, "WrongPass9");
        ResponseEntity<String> badResp = rest.postForEntity(url("/api/auth/login"), badLogin, String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, badResp.getStatusCode());
    }

    @Test
    void simulateIsAdminOnlyAndAdvancesSequence() {
        // Unauthenticated -> 401
        ResponseEntity<String> unauth = rest.postForEntity(url("/api/matches/demo/simulate"), null, String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, unauth.getStatusCode());

        // FAN -> 403
        AuthResponse fan = signupUniqueFan("simfan");
        ResponseEntity<String> fanResp = rest.exchange(
            url("/api/matches/demo/simulate"), HttpMethod.POST,
            new HttpEntity<>(new SimulateRequest(1), bearerHeaders(fan.token())), String.class);
        assertEquals(HttpStatus.FORBIDDEN, fanResp.getStatusCode());

        // ADMIN -> 200
        String adminToken = loginAdmin();
        ResponseEntity<SimulateResponseDto> adminResp = rest.exchange(
            url("/api/matches/demo/simulate"), HttpMethod.POST,
            new HttpEntity<>(new SimulateRequest(3), bearerHeaders(adminToken)), SimulateResponseDto.class);
        assertEquals(HttpStatus.OK, adminResp.getStatusCode());
        assertNotNull(adminResp.getBody());
        assertEquals(3, adminResp.getBody().simulatedCount());

        List<DeliveryDto> balls = adminResp.getBody().balls();
        assertTrue(balls.get(0).seq() < balls.get(1).seq());
        assertTrue(balls.get(1).seq() < balls.get(2).seq());

        // Verify GET /api/matches/demo/balls?since=...
        int since = balls.get(0).seq();
        ResponseEntity<BallsResponseDto> replay = rest.getForEntity(
            url("/api/matches/demo/balls?since=" + since), BallsResponseDto.class);
        assertEquals(HttpStatus.OK, replay.getStatusCode());
        assertTrue(replay.getBody().balls().stream().allMatch(b -> b.seq() > since));
    }

    @Test
    void chatEnforcesModerationAndRateLimit() {
        AuthResponse fan = signupUniqueFan("chatter");
        HttpHeaders headers = bearerHeaders(fan.token());

        // Abusive message -> 422
        ResponseEntity<String> blocked = rest.exchange(
            url("/api/matches/demo/chat"), HttpMethod.POST,
            new HttpEntity<>(new ChatRequest("You are such an idiot!"), headers), String.class);
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, blocked.getStatusCode());

        // Clean messages: first 5 allowed, 6th rate-limited with 429
        chatRateLimiter.reset();
        for (int i = 1; i <= 5; i++) {
            ResponseEntity<ChatMessageDto> ok = rest.exchange(
                url("/api/matches/demo/chat"), HttpMethod.POST,
                new HttpEntity<>(new ChatRequest("Awesome shot #" + i), headers), ChatMessageDto.class);
            assertEquals(HttpStatus.CREATED, ok.getStatusCode());
        }
        ResponseEntity<String> limited = rest.exchange(
            url("/api/matches/demo/chat"), HttpMethod.POST,
            new HttpEntity<>(new ChatRequest("Message 6 too fast"), headers), String.class);
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, limited.getStatusCode());
    }

    @Test
    void predictionPreventsDuplicatesAndScoresOnce() {
        AuthResponse fan = signupUniqueFan("pred");
        HttpHeaders headers = bearerHeaders(fan.token());

        Match match = matchRepository.findById("demo").orElseThrow();
        int targetOver = Math.min(match.getOversLimit(), match.getCurrentOverNumber() + 2);

        PredictionRequest req = new PredictionRequest(targetOver, "6-10");
        ResponseEntity<PredictionDto> created = rest.exchange(
            url("/api/matches/demo/predictions"), HttpMethod.POST,
            new HttpEntity<>(req, headers), PredictionDto.class);
        assertEquals(HttpStatus.CREATED, created.getStatusCode());

        // Duplicate -> 409
        ResponseEntity<String> dup = rest.exchange(
            url("/api/matches/demo/predictions"), HttpMethod.POST,
            new HttpEntity<>(req, headers), String.class);
        assertEquals(HttpStatus.CONFLICT, dup.getStatusCode());

        // Score once-only check (idempotent)
        Optional<PredictionService.ScoringResult> firstScore =
            predictionService.scoreCompletedOver("demo", match.getCycle(), match.getInnings(), targetOver);
        assertTrue(firstScore.isPresent());
        Optional<PredictionService.ScoringResult> secondScore =
            predictionService.scoreCompletedOver("demo", match.getCycle(), match.getInnings(), targetOver);
        assertTrue(secondScore.isEmpty());

        ResponseEntity<LeaderboardEntryDto[]> lb = rest.getForEntity(
            url("/api/matches/demo/leaderboard"), LeaderboardEntryDto[].class);
        assertEquals(HttpStatus.OK, lb.getStatusCode());
        assertNotNull(lb.getBody());
        assertTrue(lb.getBody().length >= 1);
    }

    @Test
    void askTheMatchGroundsAnswersAndRefusesUnsupportedQuestions() {
        String adminToken = loginAdmin();
        rest.exchange(url("/api/matches/demo/simulate"), HttpMethod.POST,
            new HttpEntity<>(new SimulateRequest(4), bearerHeaders(adminToken)), SimulateResponseDto.class);

        ResponseEntity<AskResponseDto> scoreResp = rest.postForEntity(
            url("/api/matches/demo/ask"), new AskRequest("Who is the top scorer?"), AskResponseDto.class);
        assertEquals(HttpStatus.OK, scoreResp.getStatusCode());
        assertNotNull(scoreResp.getBody());
        assertTrue(scoreResp.getBody().grounded());
        assertFalse(scoreResp.getBody().answer().isBlank());

        ResponseEntity<AskResponseDto> refuseResp = rest.postForEntity(
            url("/api/matches/demo/ask"), new AskRequest("What is the weather forecast tomorrow?"), AskResponseDto.class);
        assertEquals(HttpStatus.OK, refuseResp.getStatusCode());
        assertNotNull(refuseResp.getBody());
        assertFalse(refuseResp.getBody().grounded());
        assertTrue(refuseResp.getBody().answer().contains("cannot answer"));
    }

    @Test
    void webSocketReplaysMissedBallsAndStreamsLiveWithoutDuplicates() throws Exception {
        String adminToken = loginAdmin();
        // Ensure at least 3 balls exist
        ResponseEntity<SimulateResponseDto> sim = rest.exchange(
            url("/api/matches/demo/simulate"), HttpMethod.POST,
            new HttpEntity<>(new SimulateRequest(3), bearerHeaders(adminToken)), SimulateResponseDto.class);
        int latestSeq = sim.getBody().match().lastSeq();
        int since = Math.max(0, latestSeq - 2);

        BlockingQueue<JsonNode> receivedBalls = new LinkedBlockingQueue<>();
        StandardWebSocketClient client = new StandardWebSocketClient();
        WebSocketSession session = client.execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession s, TextMessage message) throws Exception {
                JsonNode node = objectMapper.readTree(message.getPayload());
                if ("ball".equals(node.path("type").asText())) {
                    receivedBalls.add(node);
                }
            }
        }, "ws://localhost:" + port + "/ws?matchId=demo&since=" + since).get(5, TimeUnit.SECONDS);

        try {
            // Collect 2 replayed balls
            JsonNode r1 = receivedBalls.poll(5, TimeUnit.SECONDS);
            JsonNode r2 = receivedBalls.poll(5, TimeUnit.SECONDS);
            assertNotNull(r1);
            assertNotNull(r2);
            assertEquals(since + 1, r1.path("seq").asInt());
            assertEquals(since + 2, r2.path("seq").asInt());

            // Now simulate 1 live ball and verify it arrives strictly in order with seq = latestSeq + 1
            rest.exchange(url("/api/matches/demo/simulate"), HttpMethod.POST,
                new HttpEntity<>(new SimulateRequest(1), bearerHeaders(adminToken)), SimulateResponseDto.class);

            JsonNode live = receivedBalls.poll(5, TimeUnit.SECONDS);
            assertNotNull(live);
            assertEquals(latestSeq + 1, live.path("seq").asInt());
            assertEquals("ball", live.path("type").asText());
        } finally {
            session.close();
        }
    }
}
