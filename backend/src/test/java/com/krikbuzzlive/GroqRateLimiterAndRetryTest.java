package com.krikbuzzlive;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzzlive.config.AppProperties;
import com.krikbuzzlive.entity.Delivery;
import com.krikbuzzlive.repository.DeliveryRepository;
import com.krikbuzzlive.service.GroqAiService;
import com.krikbuzzlive.service.GroqRateLimiter;
import com.krikbuzzlive.service.GroqRateLimiter.Priority;
import com.krikbuzzlive.service.LocalModerationService;
import com.krikbuzzlive.service.MatchWebSocketBroadcaster;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GroqRateLimiterAndRetryTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private Delivery sampleDelivery(String matchId, int seq) {
        Delivery d = new Delivery();
        d.setMatchId(matchId);
        d.setSeq(seq);
        d.setOverLabel("1." + (seq % 6));
        d.setBattingTeam("MMV");
        d.setBatterName("Rohan Sharma");
        d.setBowlerName("Lockie Reid");
        d.setEventLabel("4");
        d.setRunsOffBat(4);
        d.setTotalRuns(4);
        d.setScoreRuns(20 + seq * 4);
        d.setScoreWickets(1);
        d.setScoreOvers("1." + (seq % 6));
        d.setRunRate(10.0);
        d.setCommentarySource("PENDING");
        return d;
    }

    private AppProperties propsFor(String baseUrl) {
        AppProperties props = new AppProperties();
        props.getGroq().setApiKey("test-placeholder-key");
        props.getGroq().setBaseUrl(baseUrl);
        props.getGroq().setModel(GroqAiService.DEFAULT_MODEL);
        props.getGroq().setTimeoutMs(3000);
        props.getGroq().setMaxRequestsPerMinute(10);
        props.getGroq().setReservedInteractiveSlots(2);
        props.getGroq().setCommentaryMinIntervalMs(15_000L);
        props.getGroq().setMaxRetries(2);
        props.getGroq().setBaseBackoffMs(100L);
        props.getGroq().setMaxBackoffMs(1000L);
        props.getGroq().setMaxCooldownMs(60_000L);
        return props;
    }

    @Test
    void sharedLimiterReservesHeadroomForHighPriorityAndThrottlesCommentary() {
        AtomicLong now = new AtomicLong(100_000L);
        AppProperties.Groq cfg = new AppProperties.Groq();
        cfg.setMaxRequestsPerMinute(10);
        cfg.setReservedInteractiveSlots(2);
        cfg.setCommentaryMinIntervalMs(15_000L);

        GroqRateLimiter limiter = new GroqRateLimiter(cfg, now::get);

        // First commentary succeeds, immediate next ball (3s later) is throttled.
        assertTrue(limiter.tryAcquire(Priority.LOW).allowed());
        now.addAndGet(3_000L);
        GroqRateLimiter.AcquireResult throttled = limiter.tryAcquire(Priority.LOW);
        assertFalse(throttled.allowed());
        assertEquals("COMMENTARY_THROTTLED", throttled.reason());

        // Consume up to cap of 8 total slots (mix of LOW and HIGH)
        now.addAndGet(15_000L);
        assertTrue(limiter.tryAcquire(Priority.LOW).allowed()); // 2/10
        for (int i = 0; i < 6; i++) {
            assertTrue(limiter.tryAcquire(Priority.HIGH).allowed()); // 3..8/10
        }
        assertEquals(8, limiter.getCurrentWindowCount());

        // LOW priority is now blocked to preserve the 2 reserved interactive slots even after interval passes.
        now.addAndGet(20_000L);
        GroqRateLimiter.AcquireResult reserved = limiter.tryAcquire(Priority.LOW);
        assertFalse(reserved.allowed());
        assertEquals("RESERVED_FOR_INTERACTIVE", reserved.reason());

        // HIGH priority (Ask the Match / chat moderation) STILL gets slots 9 and 10.
        assertTrue(limiter.tryAcquire(Priority.HIGH).allowed()); // 9/10
        assertTrue(limiter.tryAcquire(Priority.HIGH).allowed()); // 10/10

        // 11th request within 60s window is blocked even for HIGH priority.
        GroqRateLimiter.AcquireResult full = limiter.tryAcquire(Priority.HIGH);
        assertFalse(full.allowed());
        assertEquals("RPM_LIMIT_REACHED", full.reason());

        // After 60s passes from first call, slot expires and opens again.
        now.set(160_001L);
        assertTrue(limiter.tryAcquire(Priority.HIGH).allowed());
    }

    @Test
    void parseRetryAfterSupportsSecondsAndHttpDateAndRejectsInvalid() {
        long now = 1_700_000_000_000L;
        assertEquals(OptionalLong.of(2000L), GroqRateLimiter.parseRetryAfterMillis("2", now));
        assertEquals(OptionalLong.of(1500L), GroqRateLimiter.parseRetryAfterMillis("1.5", now));
        String httpDate = DateTimeFormatter.RFC_1123_DATE_TIME
            .format(Instant.ofEpochMilli(now + 5000L).atZone(ZoneOffset.UTC));
        assertEquals(OptionalLong.of(5000L), GroqRateLimiter.parseRetryAfterMillis(httpDate, now));
        assertTrue(GroqRateLimiter.parseRetryAfterMillis("not-a-number", now).isEmpty());
        assertTrue(GroqRateLimiter.parseRetryAfterMillis("-3", now).isEmpty());
        assertTrue(GroqRateLimiter.parseRetryAfterMillis(null, now).isEmpty());
    }

    @Test
    void exponentialBackoffIsBounded() {
        assertEquals(1000L, GroqAiService.computeExponentialBackoff(0, 1000L, 10_000L));
        assertEquals(2000L, GroqAiService.computeExponentialBackoff(1, 1000L, 10_000L));
        assertEquals(4000L, GroqAiService.computeExponentialBackoff(2, 1000L, 10_000L));
        assertEquals(8000L, GroqAiService.computeExponentialBackoff(3, 1000L, 10_000L));
        assertEquals(10_000L, GroqAiService.computeExponentialBackoff(4, 1000L, 10_000L));
        assertEquals(10_000L, GroqAiService.computeExponentialBackoff(25, 1000L, 10_000L));
    }

    @Test
    void highPriorityRetriesOn429UsingRetryAfterAndSucceeds() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        AtomicInteger calls = new AtomicInteger(0);
        AtomicLong fakeClock = new AtomicLong(1_000_000L);
        List<Long> sleeps = new ArrayList<>();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();
        server.createContext("/openai/v1/chat/completions", exchange -> {
            int attempt = calls.incrementAndGet();
            if (attempt == 1) {
                byte[] err = "{\"error\":{\"code\":\"rate_limit_exceeded\",\"message\":\"Too many requests\"}}"
                    .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.getResponseHeaders().set("Retry-After", "0.25");
                exchange.sendResponseHeaders(429, err.length);
                exchange.getResponseBody().write(err);
                exchange.close();
                return;
            }
            byte[] ok = mapper.writeValueAsBytes(Map.of(
                "choices", List.of(Map.of("message", Map.of("content", "Cam Green leads with 59 runs.")))
            ));
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, ok.length);
            exchange.getResponseBody().write(ok);
            exchange.close();
        });
        server.start();

        AppProperties props = propsFor("http://127.0.0.1:" + port + "/openai/v1");
        GroqRateLimiter limiter = new GroqRateLimiter(props.getGroq(), fakeClock::get);
        GroqAiService service = new GroqAiService(
            props, mapper, mock(DeliveryRepository.class), mock(MatchWebSocketBroadcaster.class),
            new LocalModerationService(), limiter, fakeClock::get,
            ms -> {
                sleeps.add(ms);
                fakeClock.addAndGet(ms); // Advance virtual clock past cooldown deterministically
            }
        );

        Optional<String> answer = service.askGrounded("Who is the top scorer?", "{}");
        assertTrue(answer.isPresent());
        assertEquals("Cam Green leads with 59 runs.", answer.get());
        assertEquals(2, calls.get());
        assertEquals(List.of(250L), sleeps);
    }

    @Test
    void persistent429StopsAtMaxRetriesAndLargeRetryAfterSetsCooldownWithoutHanging() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        AtomicInteger calls = new AtomicInteger(0);
        AtomicLong fakeClock = new AtomicLong(2_000_000L);
        List<Long> sleeps = new ArrayList<>();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();
        server.createContext("/openai/v1/chat/completions", exchange -> {
            calls.incrementAndGet();
            byte[] err = "{\"error\":{\"code\":\"rate_limit_exceeded\",\"message\":\"Limit reached\"}}"
                .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            // Server asks for 30s (> maxBackoffMs=1000ms) -> must abort retry immediately and set cooldown.
            exchange.getResponseHeaders().set("Retry-After", "30");
            exchange.sendResponseHeaders(429, err.length);
            exchange.getResponseBody().write(err);
            exchange.close();
        });
        server.start();

        AppProperties props = propsFor("http://127.0.0.1:" + port + "/openai/v1");
        GroqRateLimiter limiter = new GroqRateLimiter(props.getGroq(), fakeClock::get);
        DeliveryRepository deliveryRepo = mock(DeliveryRepository.class);
        MatchWebSocketBroadcaster broadcaster = mock(MatchWebSocketBroadcaster.class);
        when(deliveryRepo.findByMatchIdAndSeq("demo", 1)).thenReturn(Optional.of(sampleDelivery("demo", 1)));

        GroqAiService service = new GroqAiService(
            props, mapper, deliveryRepo, broadcaster,
            new LocalModerationService(), limiter, fakeClock::get,
            ms -> { sleeps.add(ms); fakeClock.addAndGet(ms); }
        );

        // Ask returns empty immediately without sleeping 30s or looping.
        Optional<String> answer = service.askGrounded("Who is top scorer?", "{}");
        assertTrue(answer.isEmpty());
        assertEquals(1, calls.get());
        assertTrue(sleeps.isEmpty());
        assertEquals(30_000L, limiter.getRemainingCooldownMs());

        // Subsequent commentary while in cooldown makes ZERO Groq calls and persists TEMPLATE_FALLBACK.
        service.generateAndPersistCommentaryAsync("demo", 1);
        assertEquals(1, calls.get());
        ArgumentCaptor<Delivery> captor = ArgumentCaptor.forClass(Delivery.class);
        verify(deliveryRepo).save(captor.capture());
        assertEquals("TEMPLATE_FALLBACK", captor.getValue().getCommentarySource());
        assertTrue(captor.getValue().getCommentary().contains("FOUR!"));
    }

    @Test
    void commentaryIsThrottledAndDeduplicatedPerBallWithTemplateFallback() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        AtomicInteger calls = new AtomicInteger(0);
        AtomicLong fakeClock = new AtomicLong(5_000_000L);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();
        server.createContext("/openai/v1/chat/completions", exchange -> {
            calls.incrementAndGet();
            byte[] ok = mapper.writeValueAsBytes(Map.of(
                "choices", List.of(Map.of("message", Map.of("content", "FOUR! Crisp drive through cover.")))
            ));
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, ok.length);
            exchange.getResponseBody().write(ok);
            exchange.close();
        });
        server.start();

        AppProperties props = propsFor("http://127.0.0.1:" + port + "/openai/v1");
        GroqRateLimiter limiter = new GroqRateLimiter(props.getGroq(), fakeClock::get);
        DeliveryRepository deliveryRepo = mock(DeliveryRepository.class);
        MatchWebSocketBroadcaster broadcaster = mock(MatchWebSocketBroadcaster.class);

        Delivery d1 = sampleDelivery("demo", 1);
        Delivery d2 = sampleDelivery("demo", 2);
        Delivery d3 = sampleDelivery("demo", 3);
        Delivery alreadyDone = sampleDelivery("demo", 4);
        alreadyDone.setCommentary("Existing commentary");
        alreadyDone.setCommentarySource("GROQ");

        when(deliveryRepo.findByMatchIdAndSeq("demo", 1)).thenReturn(Optional.of(d1));
        when(deliveryRepo.findByMatchIdAndSeq("demo", 2)).thenReturn(Optional.of(d2));
        when(deliveryRepo.findByMatchIdAndSeq("demo", 3)).thenReturn(Optional.of(d3));
        when(deliveryRepo.findByMatchIdAndSeq("demo", 4)).thenReturn(Optional.of(alreadyDone));

        GroqAiService service = new GroqAiService(
            props, mapper, deliveryRepo, broadcaster,
            new LocalModerationService(), limiter, fakeClock::get, ms -> {}
        );

        // Ball 1 -> calls Groq
        service.generateAndPersistCommentaryAsync("demo", 1);
        // Duplicate call for Ball 1 -> skipped completely
        service.generateAndPersistCommentaryAsync("demo", 1);
        // Ball 2 (3s later) -> throttled, uses TEMPLATE_FALLBACK
        fakeClock.addAndGet(3_000L);
        service.generateAndPersistCommentaryAsync("demo", 2);
        // Ball 3 (15s after Ball 1) -> calls Groq again
        fakeClock.addAndGet(12_000L);
        service.generateAndPersistCommentaryAsync("demo", 3);
        // Ball 4 already has persisted commentary in DB -> skipped completely
        fakeClock.addAndGet(20_000L);
        service.generateAndPersistCommentaryAsync("demo", 4);

        assertEquals(2, calls.get(), "Expected exactly 2 Groq calls (Ball 1 and Ball 3)");
        assertEquals("GROQ", d1.getCommentarySource());
        assertEquals("TEMPLATE_FALLBACK", d2.getCommentarySource());
        assertEquals("GROQ", d3.getCommentarySource());
        verify(broadcaster, times(3)).broadcastCommentary(eq("demo"), anyInt(), anyString(), anyString());
    }
}
