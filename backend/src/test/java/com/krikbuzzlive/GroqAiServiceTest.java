package com.krikbuzzlive;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzzlive.config.AppProperties;
import com.krikbuzzlive.entity.Delivery;
import com.krikbuzzlive.repository.DeliveryRepository;
import com.krikbuzzlive.service.GroqAiService;
import com.krikbuzzlive.service.LocalModerationService;
import com.krikbuzzlive.service.MatchWebSocketBroadcaster;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GroqAiServiceTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private AppProperties createProps(String baseUrl, String model) {
        AppProperties props = new AppProperties();
        props.getGroq().setApiKey("test-placeholder-key");
        props.getGroq().setBaseUrl(baseUrl);
        props.getGroq().setModel(model);
        props.getGroq().setTimeoutMs(3000);
        return props;
    }

    @Test
    void resolveEndpointAlwaysTargetsSingleChatCompletionsPath() {
        assertEquals(
            "https://api.groq.com/openai/v1/chat/completions",
            GroqAiService.resolveChatCompletionsEndpoint("https://api.groq.com/openai/v1")
        );
        assertEquals(
            "https://api.groq.com/openai/v1/chat/completions",
            GroqAiService.resolveChatCompletionsEndpoint("https://api.groq.com/openai/v1/")
        );
        assertEquals(
            "https://api.groq.com/openai/v1/chat/completions",
            GroqAiService.resolveChatCompletionsEndpoint("https://api.groq.com/openai/v1/chat/completions")
        );
        assertEquals(
            "https://api.groq.com/openai/v1/chat/completions",
            GroqAiService.resolveChatCompletionsEndpoint("https://api.groq.com")
        );
        assertEquals(
            "https://api.groq.com/openai/v1/chat/completions",
            GroqAiService.resolveChatCompletionsEndpoint(null)
        );
    }

    @Test
    void defaultModelIsActiveGroqProductionModel() {
        AppProperties props = new AppProperties();
        assertEquals("openai/gpt-oss-20b", props.getGroq().getModel());
        assertEquals("https://api.groq.com/openai/v1", props.getGroq().getBaseUrl());
        assertEquals("openai/gpt-oss-20b", GroqAiService.DEFAULT_MODEL);
    }

    @Test
    void allThreeGroqFeaturesSendExactUrlModelAndParseResponses() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        List<String> requestedPaths = new ArrayList<>();
        List<String> authHeaders = new ArrayList<>();
        List<JsonNode> requestBodies = new ArrayList<>();
        AtomicInteger callIdx = new AtomicInteger(0);

        List<String> stubContents = List.of(
            "Cam Green is the top scorer with 59 runs.",
            "{\"allowed\": true, \"reason\": \"\"}",
            "{\"allowed\": false, \"reason\": \"Contains harassment\"}",
            "SIX! Cam Green launches Trent Miller over long-on."
        );

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();
        server.createContext("/openai/v1/chat/completions", exchange -> {
            requestedPaths.add(exchange.getRequestURI().getPath());
            authHeaders.add(exchange.getRequestHeaders().getFirst("Authorization"));
            try (InputStream in = exchange.getRequestBody()) {
                String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                requestBodies.add(mapper.readTree(body));
            }
            int i = Math.min(callIdx.getAndIncrement(), stubContents.size() - 1);
            String payload = mapper.writeValueAsString(java.util.Map.of(
                "id", "chatcmpl-test-" + i,
                "model", "openai/gpt-oss-20b",
                "choices", List.of(java.util.Map.of(
                    "index", 0,
                    "message", java.util.Map.of("role", "assistant", "content", stubContents.get(i))
                ))
            ));
            byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();

        // Intentionally pass base URL WITH trailing slash to verify no double slash / duplicate path
        String baseUrl = "http://127.0.0.1:" + port + "/openai/v1/";
        AppProperties props = createProps(baseUrl, GroqAiService.DEFAULT_MODEL);

        DeliveryRepository deliveryRepo = mock(DeliveryRepository.class);
        MatchWebSocketBroadcaster broadcaster = mock(MatchWebSocketBroadcaster.class);
        GroqAiService service = new GroqAiService(props, mapper, deliveryRepo, broadcaster, new LocalModerationService());

        // 1. Ask the Match
        Optional<String> ask = service.askGrounded("Who is the top scorer?", "{\"topScorerFullMatch\":{\"name\":\"Cam Green\",\"runs\":59}}");
        assertTrue(ask.isPresent());
        assertEquals("Cam Green is the top scorer with 59 runs.", ask.get());

        // 2. Chat Moderation (allowed)
        LocalModerationService.ModerationVerdict allowed = service.moderateChatMessage("What a fantastic chase!");
        assertTrue(allowed.allowed());
        assertEquals("GROQ", allowed.source());

        // 3. Chat Moderation (blocked by LLM even though local regex passes)
        LocalModerationService.ModerationVerdict blocked = service.moderateChatMessage("You deserve to be banned forever");
        assertFalse(blocked.allowed());
        assertEquals("GROQ", blocked.source());
        assertEquals("Contains harassment", blocked.reason());

        // 4. Ball Commentary
        Delivery delivery = new Delivery();
        delivery.setMatchId("demo");
        delivery.setSeq(42);
        delivery.setOverLabel("2.3");
        delivery.setBattingTeam("BLZ");
        delivery.setBatterName("Cam Green");
        delivery.setBowlerName("Trent Miller");
        delivery.setEventLabel("6");
        delivery.setRunsOffBat(6);
        delivery.setTotalRuns(6);
        delivery.setScoreRuns(59);
        delivery.setScoreWickets(1);
        delivery.setScoreOvers("2.3");
        delivery.setRunRate(11.8);
        when(deliveryRepo.findByMatchIdAndSeq("demo", 42)).thenReturn(Optional.of(delivery));

        service.generateAndPersistCommentaryAsync("demo", 42);

        ArgumentCaptor<Delivery> saved = ArgumentCaptor.forClass(Delivery.class);
        verify(deliveryRepo).save(saved.capture());
        assertEquals("GROQ", saved.getValue().getCommentarySource());
        assertEquals("SIX! Cam Green launches Trent Miller over long-on.", saved.getValue().getCommentary());
        verify(broadcaster).broadcastCommentary("demo", 42, "SIX! Cam Green launches Trent Miller over long-on.", "GROQ");

        // Verify all 4 HTTP requests used exact path, model, auth header, and reasoning-model budget
        assertEquals(4, requestedPaths.size());
        for (int i = 0; i < 4; i++) {
            assertEquals("/openai/v1/chat/completions", requestedPaths.get(i));
            assertEquals("Bearer test-placeholder-key", authHeaders.get(i));
            JsonNode req = requestBodies.get(i);
            assertEquals("openai/gpt-oss-20b", req.path("model").asText());
            assertEquals("low", req.path("reasoning_effort").asText());
            assertTrue(req.path("max_completion_tokens").asInt() >= 512);
            assertEquals(2, req.path("messages").size());
        }
    }

    @Test
    void http404FromGroqFallsBackSafelyWithoutThrowing() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        AtomicReference<String> seenPath = new AtomicReference<>();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();
        server.createContext("/openai/v1/chat/completions", exchange -> {
            seenPath.set(exchange.getRequestURI().getPath());
            byte[] err = "{\"error\":{\"message\":\"The model does not exist\",\"code\":\"model_not_found\"}}"
                .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(404, err.length);
            exchange.getResponseBody().write(err);
            exchange.close();
        });
        server.start();

        // Pass already-complete URL to confirm we never duplicate /chat/completions
        String fullEndpoint = "http://127.0.0.1:" + port + "/openai/v1/chat/completions";
        AppProperties props = createProps(fullEndpoint, "deprecated-model-id");
        DeliveryRepository deliveryRepo = mock(DeliveryRepository.class);
        MatchWebSocketBroadcaster broadcaster = mock(MatchWebSocketBroadcaster.class);
        GroqAiService service = new GroqAiService(props, mapper, deliveryRepo, broadcaster, new LocalModerationService());

        Optional<String> ask = service.askGrounded("Who is top scorer?", "{}");
        assertTrue(ask.isEmpty());
        assertEquals("/openai/v1/chat/completions", seenPath.get());

        LocalModerationService.ModerationVerdict mod = service.moderateChatMessage("Great bowling!");
        assertTrue(mod.allowed());
        assertEquals("LOCAL_FALLBACK", mod.source());
    }
}
