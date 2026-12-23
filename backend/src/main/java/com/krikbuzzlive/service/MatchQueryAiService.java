package com.krikbuzzlive.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzzlive.dto.AskResponseDto;
import com.krikbuzzlive.dto.LeaderboardEntryDto;
import com.krikbuzzlive.entity.Delivery;
import com.krikbuzzlive.entity.Match;
import com.krikbuzzlive.entity.MatchPlayer;
import com.krikbuzzlive.exception.ApiException;
import com.krikbuzzlive.repository.DeliveryRepository;
import com.krikbuzzlive.repository.MatchPlayerRepository;
import com.krikbuzzlive.repository.MatchRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class MatchQueryAiService {

    public static final String REFUSAL = "I cannot answer that from the available match records.";

    private final MatchRepository matchRepository;
    private final MatchPlayerRepository playerRepository;
    private final DeliveryRepository deliveryRepository;
    private final PredictionService predictionService;
    private final GroqAiService groqAiService;
    private final ObjectMapper objectMapper;

    public MatchQueryAiService(
        MatchRepository matchRepository,
        MatchPlayerRepository playerRepository,
        DeliveryRepository deliveryRepository,
        PredictionService predictionService,
        GroqAiService groqAiService,
        ObjectMapper objectMapper
    ) {
        this.matchRepository = matchRepository;
        this.playerRepository = playerRepository;
        this.deliveryRepository = deliveryRepository;
        this.predictionService = predictionService;
        this.groqAiService = groqAiService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public AskResponseDto askMatch(String matchId, String questionRaw) {
        Match match = matchRepository.findById(matchId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "Match not found: " + matchId));

        String question = questionRaw.trim();
        List<MatchPlayer> allPlayers = playerRepository.findByMatchIdOrderByTeamShortAscBattingOrderAsc(matchId);
        List<Delivery> inningsDeliveries = deliveryRepository.findByMatchIdAndCycleAndInningsOrderBySeqAsc(
            matchId, match.getCycle(), match.getInnings());
        List<Delivery> recentDeliveries = deliveryRepository.findByMatchIdOrderBySeqDesc(matchId, PageRequest.of(0, 12));
        List<LeaderboardEntryDto> leaderboard = predictionService.getLeaderboard(matchId);

        List<MatchPlayer> batters = allPlayers.stream()
            .filter(p -> p.getTeamShort().equals(match.getBattingTeam()))
            .filter(p -> p.getBallsFaced() > 0 || p.getRunsScored() > 0 || p.isOut()
                || Objects.equals(p.getId(), match.getStrikerId())
                || Objects.equals(p.getId(), match.getNonStrikerId()))
            .toList();

        List<MatchPlayer> bowlers = allPlayers.stream()
            .filter(p -> p.getTeamShort().equals(match.getBowlingTeam()))
            .filter(p -> p.getBallsBowled() > 0 || p.getWicketsTaken() > 0 || p.getRunsConceded() > 0)
            .toList();

        // Explicit out-of-scope check so neither LLM nor fallback ever fabricates unavailable facts.
        if (isOutOfScopeQuestion(question)) {
            return new AskResponseDto(matchId, question, REFUSAL, false, groqAiService.isConfigured(),
                List.of("match_state"), Instant.now());
        }

        List<String> sources = new ArrayList<>(List.of("match_state", "player_stats", "deliveries"));
        if (!leaderboard.isEmpty()) {
            sources.add("leaderboard");
        }

        Map<String, Object> snapshot = buildSnapshot(match, batters, bowlers, inningsDeliveries, recentDeliveries, leaderboard);

        if (groqAiService.isConfigured()) {
            try {
                String json = objectMapper.writeValueAsString(snapshot);
                Optional<String> aiAnswer = groqAiService.askGrounded(question, json);
                if (aiAnswer.isPresent()) {
                    String ans = aiAnswer.get().trim();
                    boolean grounded = !ans.equalsIgnoreCase(REFUSAL) && !ans.toLowerCase().contains("cannot answer that");
                    return new AskResponseDto(matchId, question, ans, grounded, true, sources, Instant.now());
                }
            } catch (Exception ignored) {
                // Fall through to deterministic DB query responder
            }
        }

        // Grounded deterministic responder using PostgreSQL data directly
        GroundedAnswer fallback = answerFromDb(question, match, batters, bowlers, inningsDeliveries, recentDeliveries, leaderboard);
        return new AskResponseDto(matchId, question, fallback.answer, fallback.grounded, false, sources, Instant.now());
    }

    private boolean isOutOfScopeQuestion(String q) {
        String lower = q.toLowerCase(Locale.ROOT);
        List<String> unsupported = List.of(
            "weather", "rain forecast", "temperature", "humidity", "ticket", "price",
            "salary", "net worth", "wife", "age", "birthday", "world cup 20", "ipl 20",
            "who will win", "predict the winner", "umpire", "toss", "commentator name",
            "bitcoin", "stock", "president", "capital of", "recipe", "joke", "poem"
        );
        return unsupported.stream().anyMatch(lower::contains);
    }

    private GroundedAnswer answerFromDb(
        String q,
        Match match,
        List<MatchPlayer> batters,
        List<MatchPlayer> bowlers,
        List<Delivery> inningsDeliveries,
        List<Delivery> recentDeliveries,
        List<LeaderboardEntryDto> leaderboard
    ) {
        String lower = q.toLowerCase(Locale.ROOT);

        // Top scorer
        if (lower.contains("top scorer") || lower.contains("highest scorer") || lower.contains("most runs")
            || lower.contains("leading scorer") || lower.contains("best batter") || lower.contains("best batsman")) {
            Optional<MatchPlayer> top = batters.stream()
                .max(Comparator.comparingInt(MatchPlayer::getRunsScored)
                    .thenComparing(Comparator.comparingInt(MatchPlayer::getBallsFaced).reversed()));
            if (top.isEmpty() || top.get().getRunsScored() == 0) {
                return new GroundedAnswer("No runs have been scored yet in the current innings (" + match.getBattingTeam() + " " + match.getRuns() + "/" + match.getWickets() + ").", true);
            }
            MatchPlayer p = top.get();
            return new GroundedAnswer(String.format(
                "%s (%s) is the top scorer with %d runs off %d balls (%d fours, %d sixes, SR %.2f).",
                p.getName(), p.getTeamShort(), p.getRunsScored(), p.getBallsFaced(),
                p.getFours(), p.getSixes(), p.getStrikeRate()
            ), true);
        }

        // Top wicket taker / best bowler
        if (lower.contains("wicket taker") || lower.contains("most wickets") || lower.contains("leading bowler")
            || lower.contains("best bowler") || lower.contains("top bowler")) {
            Optional<MatchPlayer> top = bowlers.stream()
                .max(Comparator.comparingInt(MatchPlayer::getWicketsTaken)
                    .thenComparing(Comparator.comparingInt(MatchPlayer::getRunsConceded).reversed()));
            if (top.isEmpty() || top.get().getWicketsTaken() == 0) {
                return new GroundedAnswer("No wickets have fallen yet in the current innings.", true);
            }
            MatchPlayer p = top.get();
            return new GroundedAnswer(String.format(
                "%s (%s) leads the bowling attack with %d wicket%s for %d runs in %s overs (economy %.2f).",
                p.getName(), p.getTeamShort(), p.getWicketsTaken(), p.getWicketsTaken() == 1 ? "" : "s",
                p.getRunsConceded(), p.getOversBowled(), p.getEconomy()
            ), true);
        }

        // Current score / summary
        if (lower.contains("score") || lower.contains("status") || lower.contains("summary") || lower.contains("who is batting")) {
            String base = String.format("%s is %d/%d in %s overs (RR %.2f) against %s.",
                match.getBattingTeam(), match.getRuns(), match.getWickets(), match.getOversFormatted(),
                match.getRunRate(), match.getBowlingTeam());
            if (match.getTargetRuns() != null) {
                int needed = Math.max(0, match.getTargetRuns() - match.getRuns());
                base += String.format(" Target: %d (%d runs needed).", match.getTargetRuns(), needed);
            }
            return new GroundedAnswer(base, true);
        }

        // Run rate
        if (lower.contains("run rate") || lower.contains("rr")) {
            return new GroundedAnswer(String.format(
                "The current run rate for %s is %.2f runs per over (%d/%d in %s overs).",
                match.getBattingTeam(), match.getRunRate(), match.getRuns(), match.getWickets(), match.getOversFormatted()
            ), true);
        }

        // Extras / wides / no balls
        if (lower.contains("extra") || lower.contains("wide") || lower.contains("no ball") || lower.contains("no-ball")) {
            return new GroundedAnswer(String.format(
                "%s has conceded %d extras so far (%d wide runs and %d no-ball runs).",
                match.getBowlingTeam(), match.getExtras(), match.getWides(), match.getNoBalls()
            ), true);
        }

        // Boundaries / fours / sixes
        if (lower.contains("boundar") || lower.contains("six") || lower.contains("four")) {
            long fours = inningsDeliveries.stream().filter(d -> d.getRunsOffBat() == 4).count();
            long sixes = inningsDeliveries.stream().filter(d -> d.getRunsOffBat() == 6).count();
            return new GroundedAnswer(String.format(
                "In the current innings, %s has hit %d fours and %d sixes (%d total boundaries).",
                match.getBattingTeam(), fours, sixes, fours + sixes
            ), true);
        }

        // Wickets / dismissals
        if (lower.contains("wicket") || lower.contains("out") || lower.contains("dismiss")) {
            List<Delivery> wk = inningsDeliveries.stream().filter(Delivery::isWicket).toList();
            if (wk.isEmpty()) {
                return new GroundedAnswer("No wickets have fallen yet in the current innings.", true);
            }
            String details = wk.stream()
                .map(d -> d.getDismissedPlayer() + " (" + d.getWicketType() + " b " + d.getBowlerName() + ", " + d.getOverLabel() + ")")
                .reduce((a, b) -> a + "; " + b).orElse("");
            return new GroundedAnswer(match.getWickets() + " wicket(s) fallen: " + details + ".", true);
        }

        // Last ball / recent delivery
        if (lower.contains("last ball") || lower.contains("previous ball") || lower.contains("latest")) {
            if (recentDeliveries.isEmpty()) {
                return new GroundedAnswer("No deliveries have been bowled yet in this match.", true);
            }
            Delivery d = recentDeliveries.get(0);
            return new GroundedAnswer(String.format(
                "Last delivery (seq #%d, over %s): %s to %s — %s (%d total run%s). Score: %s %d/%d.",
                d.getSeq(), d.getOverLabel(), d.getBowlerName(), d.getBatterName(),
                d.getEventLabel(), d.getTotalRuns(), d.getTotalRuns() == 1 ? "" : "s",
                d.getBattingTeam(), d.getScoreRuns(), d.getScoreWickets()
            ), true);
        }

        // Partnership
        if (lower.contains("partnership")) {
            return new GroundedAnswer(String.format(
                "The current partnership is %d runs off %d legal balls.",
                match.getPartnershipRuns(), match.getPartnershipBalls()
            ), true);
        }

        // Leaderboard
        if (lower.contains("leaderboard") || lower.contains("prediction leader") || lower.contains("top fan")) {
            if (leaderboard.isEmpty()) {
                return new GroundedAnswer("No predictions have been scored yet for this match.", true);
            }
            LeaderboardEntryDto leader = leaderboard.get(0);
            return new GroundedAnswer(String.format(
                "%s leads the prediction leaderboard with %d points (%d exact hits, %d adjacent hits).",
                leader.name(), leader.totalPoints(), leader.exactHits(), leader.adjacentHits()
            ), true);
        }

        // Overs / venue / teams
        if (lower.contains("over")) {
            return new GroundedAnswer(String.format(
                "The match is currently at %s overs (%d legal balls bowled in innings %d, limit %d overs).",
                match.getOversFormatted(), match.getLegalBalls(), match.getInnings(), match.getOversLimit()
            ), true);
        }
        if (lower.contains("venue") || lower.contains("where") || lower.contains("stadium")) {
            return new GroundedAnswer("The match is being played at " + match.getVenue() + ".", true);
        }
        if (lower.contains("team") || lower.contains("playing")) {
            return new GroundedAnswer(String.format("%s (%s) vs %s (%s) — %s format.",
                match.getTeamAName(), match.getTeamAShort(), match.getTeamBName(), match.getTeamBShort(), match.getFormat()), true);
        }

        // Default strict refusal when the question cannot be matched to known DB statistics.
        return new GroundedAnswer(REFUSAL, false);
    }

    private Map<String, Object> buildSnapshot(
        Match match,
        List<MatchPlayer> batters,
        List<MatchPlayer> bowlers,
        List<Delivery> inningsDeliveries,
        List<Delivery> recentDeliveries,
        List<LeaderboardEntryDto> leaderboard
    ) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("matchId", match.getId());
        m.put("title", match.getTitle());
        m.put("venue", match.getVenue());
        m.put("format", match.getFormat());
        m.put("innings", match.getInnings());
        m.put("battingTeam", match.getBattingTeam());
        m.put("bowlingTeam", match.getBowlingTeam());
        m.put("runs", match.getRuns());
        m.put("wickets", match.getWickets());
        m.put("overs", match.getOversFormatted());
        m.put("legalBalls", match.getLegalBalls());
        m.put("runRate", match.getRunRate());
        m.put("extras", match.getExtras());
        m.put("wides", match.getWides());
        m.put("noBalls", match.getNoBalls());
        m.put("targetRuns", match.getTargetRuns());
        m.put("partnershipRuns", match.getPartnershipRuns());
        m.put("partnershipBalls", match.getPartnershipBalls());
        m.put("fours", inningsDeliveries.stream().filter(d -> d.getRunsOffBat() == 4).count());
        m.put("sixes", inningsDeliveries.stream().filter(d -> d.getRunsOffBat() == 6).count());

        m.put("batters", batters.stream().map(p -> Map.of(
            "name", p.getName(),
            "team", p.getTeamShort(),
            "runs", p.getRunsScored(),
            "balls", p.getBallsFaced(),
            "fours", p.getFours(),
            "sixes", p.getSixes(),
            "strikeRate", p.getStrikeRate(),
            "out", p.isOut()
        )).toList());

        m.put("bowlers", bowlers.stream().map(p -> Map.of(
            "name", p.getName(),
            "team", p.getTeamShort(),
            "overs", p.getOversBowled(),
            "runsConceded", p.getRunsConceded(),
            "wickets", p.getWicketsTaken(),
            "economy", p.getEconomy()
        )).toList());

        m.put("recentBalls", recentDeliveries.stream().limit(8).map(d -> Map.of(
            "seq", d.getSeq(),
            "over", d.getOverLabel(),
            "batter", d.getBatterName(),
            "bowler", d.getBowlerName(),
            "event", d.getEventLabel(),
            "totalRuns", d.getTotalRuns(),
            "wicket", d.isWicket()
        )).toList());

        if (!leaderboard.isEmpty()) {
            m.put("leaderboardTop5", leaderboard.stream().limit(5).toList());
        }
        return m;
    }

    private record GroundedAnswer(String answer, boolean grounded) {}
}
