package com.krikbuzzlive.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzzlive.config.AppProperties;
import com.krikbuzzlive.entity.Delivery;
import com.krikbuzzlive.repository.DeliveryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

@Service
public class GroqAiService {

    public static final String DEFAULT_BASE_URL = "https://api.groq.com/openai/v1";
    public static final String DEFAULT_MODEL = "openai/gpt-oss-20b";
    private static final String CHAT_COMPLETIONS_PATH = "/chat/completions";
    private static final int MAX_COMMENTARY_DEDUP_KEYS = 500;

    private static final Logger log = LoggerFactory.getLogger(GroqAiService.class);

    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private volatile HttpClient httpClient;
    private final DeliveryRepository deliveryRepository;
    private final MatchWebSocketBroadcaster broadcaster;
    private final LocalModerationService localModerationService;
    private final GroqRateLimiter rateLimiter;
    private final LongSupplier clockMs;
    private final LongConsumer sleeper;

    // Bounded insertion-ordered dedup map to prevent duplicate Groq commentary calls for the same ball.
    private final Set<String> processedCommentaryKeys = Collections.newSetFromMap(
        new LinkedHashMap<>(128, 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                return size() > MAX_COMMENTARY_DEDUP_KEYS;
            }
        }
    );

    @Autowired
    public GroqAiService(
        AppProperties appProperties,
        ObjectMapper objectMapper,
        DeliveryRepository deliveryRepository,
        MatchWebSocketBroadcaster broadcaster,
        LocalModerationService localModerationService,
        GroqRateLimiter rateLimiter
    ) {
        this(
            appProperties,
            objectMapper,
            deliveryRepository,
            broadcaster,
            localModerationService,
            rateLimiter,
            System::currentTimeMillis,
            GroqAiService::sleepQuietly
        );
    }

    public GroqAiService(
        AppProperties appProperties,
        ObjectMapper objectMapper,
        DeliveryRepository deliveryRepository,
        MatchWebSocketBroadcaster broadcaster,
        LocalModerationService localModerationService
    ) {
        this(
            appProperties,
            objectMapper,
            deliveryRepository,
            broadcaster,
            localModerationService,
            new GroqRateLimiter(appProperties),
            System::currentTimeMillis,
            GroqAiService::sleepQuietly
        );
    }

    public GroqAiService(
        AppProperties appProperties,
        ObjectMapper objectMapper,
        DeliveryRepository deliveryRepository,
        MatchWebSocketBroadcaster broadcaster,
        LocalModerationService localModerationService,
        GroqRateLimiter rateLimiter,
        LongSupplier clockMs,
        LongConsumer sleeper
    ) {
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        this.deliveryRepository = deliveryRepository;
        this.broadcaster = broadcaster;
        this.localModerationService = localModerationService;
        this.rateLimiter = rateLimiter;
        this.clockMs = clockMs;
        this.sleeper = sleeper;
    }

    /**
     * Lazily constructs the JDK HttpClient only when Groq is actually configured and called,
     * avoiding selector-thread and TLS buffer allocations when AI is disabled or idle.
     */
    private HttpClient getHttpClient() {
        HttpClient client = this.httpClient;
        if (client == null) {
            synchronized (this) {
                client = this.httpClient;
                if (client == null) {
                    client = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofMillis(Math.max(1000, appProperties.getGroq().getTimeoutMs())))
                        .build();
                    this.httpClient = client;
                }
            }
        }
        return client;
    }

    public boolean isConfigured() {
        return appProperties.getGroq().isConfigured();
    }

    public GroqRateLimiter getRateLimiter() {
        return rateLimiter;
    }

    /**
     * Resolves the Groq chat completions endpoint safely without duplicating path segments.
     * Always produces "<origin>/openai/v1/chat/completions" for Groq hosts.
     */
    public String resolveChatCompletionsEndpoint() {
        return resolveChatCompletionsEndpoint(appProperties.getGroq().getBaseUrl());
    }

    public static String resolveChatCompletionsEndpoint(String configuredBaseUrl) {
        String raw = (configuredBaseUrl == null || configuredBaseUrl.isBlank())
            ? DEFAULT_BASE_URL
            : configuredBaseUrl.trim();
        raw = raw.replaceAll("/+$", "");

        if (raw.endsWith(CHAT_COMPLETIONS_PATH)) {
            return raw;
        }
        if (raw.endsWith("/openai/v1")) {
            return raw + CHAT_COMPLETIONS_PATH;
        }
        if (raw.endsWith("/v1")) {
            return raw + CHAT_COMPLETIONS_PATH;
        }
        if (raw.equalsIgnoreCase("https://api.groq.com") || raw.equalsIgnoreCase("http://api.groq.com")) {
            return raw + "/openai/v1" + CHAT_COMPLETIONS_PATH;
        }
        return raw + CHAT_COMPLETIONS_PATH;
    }

    public String resolveModel() {
        String model = appProperties.getGroq().getModel();
        return (model == null || model.isBlank()) ? DEFAULT_MODEL : model.trim();
    }

    /**
     * Generates short factual commentary asynchronously AFTER the ball is stored and broadcast.
     * Never blocks live WebSocket delivery, simulator ticks, or ball persistence.
     * Deduplicates per (matchId, seq) and uses LOW priority throttling so interactive features
     * (Ask the Match & chat moderation) always retain rate-limit headroom.
     */
    @Async("aiTaskExecutor")
    public void generateAndPersistCommentaryAsync(String matchId, int seq) {
        String dedupKey = matchId + ":" + seq;
        synchronized (processedCommentaryKeys) {
            if (!processedCommentaryKeys.add(dedupKey)) {
                log.debug("Skipping duplicate commentary request for {}", dedupKey);
                return;
            }
        }

        try {
            Optional<Delivery> opt = deliveryRepository.findByMatchIdAndSeq(matchId, seq);
            if (opt.isEmpty()) {
                return;
            }
            Delivery ball = opt.get();

            // Also guard against DB-level duplicate generation (e.g. after server restart).
            if (ball.getCommentary() != null && !ball.getCommentary().isBlank()
                && !"PENDING".equalsIgnoreCase(ball.getCommentarySource())) {
                log.debug("Commentary already persisted for {} ({}); skipping duplicate call.",
                    dedupKey, ball.getCommentarySource());
                return;
            }

            String commentary = null;
            String source = "TEMPLATE_FALLBACK";

            if (isConfigured()) {
                Optional<String> aiText = callGroqChat(
                    "You are a crisp T20 cricket commentator. Write ONE short, punchy commentary sentence (max 22 words) using ONLY the exact ball facts provided. Never invent shots, speeds, stadium details, or statistics not present in the facts.",
                    buildCommentaryPrompt(ball),
                    0.4,
                    512,
                    GroqRateLimiter.Priority.LOW
                );
                if (aiText.isPresent() && !aiText.get().isBlank()) {
                    commentary = cleanSingleSentence(aiText.get());
                    source = "GROQ";
                }
            }

            if (commentary == null || commentary.isBlank()) {
                commentary = buildTemplateCommentary(ball);
                source = "TEMPLATE_FALLBACK";
            }

            ball.setCommentary(commentary);
            ball.setCommentarySource(source);
            deliveryRepository.save(ball);

            broadcaster.broadcastCommentary(matchId, seq, commentary, source);
        } catch (Exception ex) {
            log.warn("Async commentary generation failed for match {} seq {}: {}", matchId, seq, ex.getMessage());
        }
    }

    /**
     * Moderates chat message using local guard + HIGH priority Groq API (when configured).
     * Handles rate limits, timeouts, and errors safely.
     */
    public LocalModerationService.ModerationVerdict moderateChatMessage(String message) {
        // Fast deterministic check always runs first.
        LocalModerationService.ModerationVerdict localVerdict = localModerationService.check(message);
        if (!localVerdict.allowed()) {
            return localVerdict;
        }

        if (!isConfigured()) {
            return new LocalModerationService.ModerationVerdict(true, null, "LOCAL_FALLBACK");
        }

        String systemPrompt = """
            You are a strict live-sports chat content moderator.
            Classify whether the user message is safe for a family-friendly cricket fan chat.
            Block hate speech, slurs, harassment, threats, explicit profanity, sexual content, or spam scams.
            Mild cricket banter (e.g. "terrible bowling", "what a choke", "bowler got smashed") is ALLOWED.
            Respond with STRICT JSON only: {"allowed": true|false, "reason": "short reason if blocked else empty string"}
            """;

        Optional<String> raw = callGroqChat(
            systemPrompt, "Message: " + message, 0.0, 512, GroqRateLimiter.Priority.HIGH);
        if (raw.isEmpty()) {
            if (appProperties.getChat().isModerationFailClosed()) {
                return new LocalModerationService.ModerationVerdict(false,
                    "Moderation service temporarily unavailable. Please try again shortly.", "MODERATION_UNAVAILABLE");
            }
            return new LocalModerationService.ModerationVerdict(true, null, "LOCAL_FALLBACK");
        }

        try {
            String jsonText = extractJsonObject(raw.get());
            JsonNode node = objectMapper.readTree(jsonText);
            boolean allowed = node.path("allowed").asBoolean(true);
            String reason = node.path("reason").asText("Message violated community guidelines.");
            if (!allowed) {
                return new LocalModerationService.ModerationVerdict(false, reason, "GROQ");
            }
            return new LocalModerationService.ModerationVerdict(true, null, "GROQ");
        } catch (Exception ex) {
            log.warn("Could not parse Groq moderation JSON response; using local fallback: {}", ex.getMessage());
            return new LocalModerationService.ModerationVerdict(true, null, "LOCAL_FALLBACK");
        }
    }

    /**
     * Formulates a grounded answer strictly from PostgreSQL match snapshot JSON (HIGH priority).
     */
    public Optional<String> askGrounded(String question, String factualSnapshotJson) {
        if (!isConfigured()) {
            return Optional.empty();
        }
        String systemPrompt = """
            You are KRIKBUZZ LIVE Match Analyst.
            Answer the user's question using ONLY the JSON match statistics provided below.
            Rules:
            - When verifiedSqlAnswer is present, treat it as the authoritative ground truth computed directly from PostgreSQL deliveries. Keep all player names, teams, innings labels, and numbers identical to it.
            - Never invent, extrapolate, or guess any statistic, score, player attribute, weather, history, or future outcome.
            - If the answer is NOT directly supported by the JSON data, reply EXACTLY with:
              "I cannot answer that from the available match records."
            - Keep answers concise, clear, and factual (1-3 sentences).
            """;
        String userPrompt = "MATCH_DATA_JSON:\n" + factualSnapshotJson + "\n\nQUESTION: " + question;
        return callGroqChat(systemPrompt, userPrompt, 0.1, 800, GroqRateLimiter.Priority.HIGH);
    }

    private Optional<String> callGroqChat(
        String systemPrompt,
        String userPrompt,
        double temperature,
        int maxCompletionTokens,
        GroqRateLimiter.Priority priority
    ) {
        String endpoint = resolveChatCompletionsEndpoint();
        String model = resolveModel();
        int maxRetries = priority == GroqRateLimiter.Priority.HIGH
            ? Math.max(0, appProperties.getGroq().getMaxRetries())
            : 0; // Background commentary never retries on 429; uses template fallback immediately.
        long baseBackoffMs = Math.max(50L, appProperties.getGroq().getBaseBackoffMs());
        long maxBackoffMs = Math.max(baseBackoffMs, appProperties.getGroq().getMaxBackoffMs());

        String json;
        try {
            Map<String, Object> body = buildRequestBody(model, systemPrompt, userPrompt, temperature, maxCompletionTokens);
            json = objectMapper.writeValueAsString(body);
        } catch (Exception ex) {
            log.warn("Failed to serialize Groq request payload: {}", ex.getMessage());
            return Optional.empty();
        }

        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            GroqRateLimiter.AcquireResult slot = rateLimiter.tryAcquire(priority);
            if (!slot.allowed()) {
                log.debug("Groq call skipped (priority={}, reason={}, retryAfterMs={})",
                    priority, slot.reason(), slot.retryAfterMs());
                return Optional.empty();
            }

            try {
                HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .header("Authorization", "Bearer " + appProperties.getGroq().getApiKey().trim())
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofMillis(Math.max(1000, appProperties.getGroq().getTimeoutMs())))
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();

                HttpResponse<String> resp = getHttpClient().send(req, HttpResponse.BodyHandlers.ofString());
                int status = resp.statusCode();

                if (status == 429) {
                    long backoffMs = computeExponentialBackoff(attempt, baseBackoffMs, maxBackoffMs);
                    OptionalLong retryAfterHeader = GroqRateLimiter.parseRetryAfterMillis(
                        resp.headers().firstValue("Retry-After").orElse(null),
                        clockMs.getAsLong()
                    );
                    long waitMs = retryAfterHeader.isPresent() ? retryAfterHeader.getAsLong() : backoffMs;
                    // Activate shared cooldown across ALL Groq features (commentary, Ask, moderation).
                    rateLimiter.recordRateLimited(waitMs);

                    log.warn("Groq API returned HTTP 429 (priority={}, attempt={}/{}, waitMs={}, retryAfterHeader={}) endpoint={} model={} detail={}",
                        priority, attempt + 1, maxRetries + 1, waitMs,
                        retryAfterHeader.isPresent() ? retryAfterHeader.getAsLong() + "ms" : "absent",
                        endpoint, model, summarizeErrorBody(resp.body()));

                    if (attempt >= maxRetries || waitMs > maxBackoffMs) {
                        return Optional.empty();
                    }
                    sleeper.accept(Math.max(1L, waitMs));
                    continue;
                }

                if (status < 200 || status >= 300) {
                    log.warn("Groq API returned HTTP {} for endpoint={} model={} detail={}",
                        status, endpoint, model, summarizeErrorBody(resp.body()));
                    return Optional.empty();
                }

                JsonNode root = objectMapper.readTree(resp.body());
                String content = root.path("choices").path(0).path("message").path("content").asText("");
                if (content.isBlank()) {
                    log.warn("Groq API returned empty message content for endpoint={} model={}", endpoint, model);
                    return Optional.empty();
                }
                return Optional.of(content.trim());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return Optional.empty();
            } catch (Exception ex) {
                log.warn("Groq API request failed for endpoint={} model={}: {}", endpoint, model, ex.getMessage());
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    public static long computeExponentialBackoff(int attempt, long baseBackoffMs, long maxBackoffMs) {
        long safeBase = Math.max(1L, baseBackoffMs);
        long safeMax = Math.max(safeBase, maxBackoffMs);
        int shift = Math.min(Math.max(0, attempt), 20);
        long scaled = safeBase * (1L << shift);
        return Math.min(safeMax, scaled > 0 ? scaled : safeMax);
    }

    Map<String, Object> buildRequestBody(String model, String systemPrompt, String userPrompt, double temperature, int maxCompletionTokens) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("temperature", temperature);
        body.put("max_completion_tokens", maxCompletionTokens);
        // Reasoning models (e.g. openai/gpt-oss-20b) share the completion token budget with internal reasoning.
        if (model.startsWith("openai/gpt-oss-")) {
            body.put("reasoning_effort", "low");
        }
        body.put("messages", List.of(
            Map.of("role", "system", "content", systemPrompt),
            Map.of("role", "user", "content", userPrompt)
        ));
        return body;
    }

    private String summarizeErrorBody(String body) {
        if (body == null || body.isBlank()) {
            return "<empty>";
        }
        try {
            JsonNode err = objectMapper.readTree(body).path("error");
            String code = err.path("code").asText("");
            String message = err.path("message").asText("");
            if (!code.isEmpty() || !message.isEmpty()) {
                return (code.isEmpty() ? "" : code + ": ") + message;
            }
        } catch (Exception ignored) {
            // Fall through to truncated snippet
        }
        String sanitized = body.replaceAll("\\s+", " ").trim();
        return sanitized.length() > 200 ? sanitized.substring(0, 197) + "..." : sanitized;
    }

    private String buildCommentaryPrompt(Delivery b) {
        return String.format(
            "Over %s | Bowler: %s | Batter: %s | Event: %s | Runs off bat: %d | Extras: %d (%s) | Total runs: %d | Wicket: %s (%s) | Updated score: %s %d/%d (%s overs, RR %.2f)",
            b.getOverLabel(), b.getBowlerName(), b.getBatterName(), b.getEventLabel(),
            b.getRunsOffBat(), b.getExtraRuns(), b.getExtraType() == null ? "none" : b.getExtraType(),
            b.getTotalRuns(), b.isWicket(), b.getWicketType() == null ? "none" : b.getWicketType(),
            b.getBattingTeam(), b.getScoreRuns(), b.getScoreWickets(), b.getScoreOvers(), b.getRunRate()
        );
    }

    public String buildTemplateCommentary(Delivery b) {
        if (b.isWicket()) {
            String how = b.getWicketType() == null ? "out" : b.getWicketType().toLowerCase().replace('_', ' ');
            return String.format("WICKET! %s dismisses %s (%s). %s now %d/%d in %s overs.",
                b.getBowlerName(), b.getDismissedPlayer() != null ? b.getDismissedPlayer() : b.getBatterName(),
                how, b.getBattingTeam(), b.getScoreRuns(), b.getScoreWickets(), b.getScoreOvers());
        }
        if ("WIDE".equals(b.getExtraType())) {
            return String.format("Wide ball from %s to %s; %d extra run%s added. %s %d/%d (%s).",
                b.getBowlerName(), b.getBatterName(), b.getTotalRuns(), b.getTotalRuns() == 1 ? "" : "s",
                b.getBattingTeam(), b.getScoreRuns(), b.getScoreWickets(), b.getScoreOvers());
        }
        if ("NO_BALL".equals(b.getExtraType())) {
            return String.format("No-ball by %s! %d total run%s recorded (%d off the bat). %s %d/%d (%s).",
                b.getBowlerName(), b.getTotalRuns(), b.getTotalRuns() == 1 ? "" : "s", b.getRunsOffBat(),
                b.getBattingTeam(), b.getScoreRuns(), b.getScoreWickets(), b.getScoreOvers());
        }
        return switch (b.getRunsOffBat()) {
            case 6 -> String.format("SIX! %s strikes %s for 6 runs. %s moves to %d/%d (%s).",
                b.getBatterName(), b.getBowlerName(), b.getBattingTeam(), b.getScoreRuns(), b.getScoreWickets(), b.getScoreOvers());
            case 4 -> String.format("FOUR! %s takes 4 runs off %s. %s moves to %d/%d (%s).",
                b.getBatterName(), b.getBowlerName(), b.getBattingTeam(), b.getScoreRuns(), b.getScoreWickets(), b.getScoreOvers());
            case 0 -> String.format("Dot ball from %s to %s, no run. %s %d/%d (%s).",
                b.getBatterName(), b.getBowlerName(), b.getBattingTeam(), b.getScoreRuns(), b.getScoreWickets(), b.getScoreOvers());
            default -> String.format("%s takes %d run%s off %s. %s %d/%d (%s).",
                b.getBatterName(), b.getRunsOffBat(), b.getRunsOffBat() == 1 ? "" : "s", b.getBowlerName(),
                b.getBattingTeam(), b.getScoreRuns(), b.getScoreWickets(), b.getScoreOvers());
        };
    }

    private String cleanSingleSentence(String text) {
        String cleaned = text.replaceAll("^\"|\"$", "").replaceAll("\\s+", " ").trim();
        return cleaned.length() > 260 ? cleaned.substring(0, 257) + "..." : cleaned;
    }

    private String extractJsonObject(String text) {
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return text;
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
