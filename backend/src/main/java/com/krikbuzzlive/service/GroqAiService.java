package com.krikbuzzlive.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzzlive.config.AppProperties;
import com.krikbuzzlive.entity.Delivery;
import com.krikbuzzlive.entity.Match;
import com.krikbuzzlive.repository.DeliveryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class GroqAiService {

    private static final Logger log = LoggerFactory.getLogger(GroqAiService.class);

    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final DeliveryRepository deliveryRepository;
    private final MatchWebSocketBroadcaster broadcaster;
    private final LocalModerationService localModerationService;

    public GroqAiService(
        AppProperties appProperties,
        ObjectMapper objectMapper,
        DeliveryRepository deliveryRepository,
        MatchWebSocketBroadcaster broadcaster,
        LocalModerationService localModerationService
    ) {
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        this.deliveryRepository = deliveryRepository;
        this.broadcaster = broadcaster;
        this.localModerationService = localModerationService;
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(Math.max(1000, appProperties.getGroq().getTimeoutMs())))
            .build();
    }

    public boolean isConfigured() {
        return appProperties.getGroq().isConfigured();
    }

    /**
     * Generates short factual commentary asynchronously AFTER the ball is stored and broadcast.
     * Never blocks live WebSocket delivery.
     */
    @Async("aiTaskExecutor")
    public void generateAndPersistCommentaryAsync(String matchId, int seq) {
        try {
            Optional<Delivery> opt = deliveryRepository.findByMatchIdAndSeq(matchId, seq);
            if (opt.isEmpty()) {
                return;
            }
            Delivery ball = opt.get();
            String commentary = null;
            String source = "TEMPLATE_FALLBACK";

            if (isConfigured()) {
                Optional<String> aiText = callGroqChat(
                    "You are a crisp T20 cricket commentator. Write ONE short, punchy commentary sentence (max 22 words) using ONLY the exact ball facts provided. Never invent shots, speeds, stadium details, or statistics not present in the facts.",
                    buildCommentaryPrompt(ball),
                    0.4,
                    70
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
     * Moderates chat message using local guard + Groq API (when configured).
     * Handles Groq timeouts/errors safely.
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

        Optional<String> raw = callGroqChat(systemPrompt, "Message: " + message, 0.0, 80);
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
     * Formulates a grounded answer strictly from PostgreSQL match snapshot JSON.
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
        return callGroqChat(systemPrompt, userPrompt, 0.1, 200);
    }

    private Optional<String> callGroqChat(String systemPrompt, String userPrompt, double temperature, int maxTokens) {
        try {
            String baseUrl = appProperties.getGroq().getBaseUrl().replaceAll("/+$", "");
            String endpoint = baseUrl + "/chat/completions";

            Map<String, Object> body = Map.of(
                "model", appProperties.getGroq().getModel(),
                "temperature", temperature,
                "max_tokens", maxTokens,
                "messages", List.of(
                    Map.of("role", "system", "content", systemPrompt),
                    Map.of("role", "user", "content", userPrompt)
                )
            );

            String json = objectMapper.writeValueAsString(body);
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .header("Authorization", "Bearer " + appProperties.getGroq().getApiKey())
                .header("Content-Type", "application/json")
                .timeout(Duration.ofMillis(Math.max(1000, appProperties.getGroq().getTimeoutMs())))
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                log.warn("Groq API returned HTTP {}", resp.statusCode());
                return Optional.empty();
            }

            JsonNode root = objectMapper.readTree(resp.body());
            String content = root.path("choices").path(0).path("message").path("content").asText("");
            return content.isBlank() ? Optional.empty() : Optional.of(content.trim());
        } catch (Exception ex) {
            log.warn("Groq API request failed: {}", ex.getMessage());
            return Optional.empty();
        }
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
                b.getBowlerName(), b.getBatterName(), b.getBattingTeam(), b.getScoreRuns(), b.getScoreWickets(), b.getScoreOvers());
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
}
