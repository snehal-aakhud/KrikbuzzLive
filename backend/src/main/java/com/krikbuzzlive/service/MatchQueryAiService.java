package com.krikbuzzlive.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzzlive.dto.AskResponseDto;
import com.krikbuzzlive.dto.LeaderboardEntryDto;
import com.krikbuzzlive.entity.Delivery;
import com.krikbuzzlive.entity.Match;
import com.krikbuzzlive.entity.MatchPlayer;
import com.krikbuzzlive.exception.ApiException;
import com.krikbuzzlive.repository.DeliveryRepository;
import com.krikbuzzlive.repository.MatchRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

@Service
public class MatchQueryAiService {

    private static final Logger log = LoggerFactory.getLogger(MatchQueryAiService.class);
    public static final String REFUSAL = "I cannot answer that from the available match records.";

    private static final Pattern PAT_INNINGS_1 = Pattern.compile("\\b(first\\s+innings|1st\\s+innings|innings\\s*1|inn\\s*1)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_INNINGS_2 = Pattern.compile("\\b(second\\s+innings|2nd\\s+innings|innings\\s*2|inn\\s*2)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_CURRENT_INNINGS = Pattern.compile("\\b(current\\s+innings|this\\s+innings|ongoing\\s+innings|batting\\s+now|right\\s+now)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_FULL_MATCH = Pattern.compile("\\b(full\\s+match|whole\\s+match|entire\\s+match|overall|both\\s+innings|all\\s+innings|in\\s+the\\s+match)\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern PAT_TOP_SCORER = Pattern.compile("\\b(top\\s+scorer|highest\\s+scorer|most\\s+runs|leading\\s+scorer|leading\\s+run|best\\s+batter|best\\s+batsman|top\\s+batter|top\\s+batsman|highest\\s+run|orange\\s+cap)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_TOP_BOWLER = Pattern.compile("\\b(wicket\\s+taker|most\\s+wickets|leading\\s+bowler|best\\s+bowler|top\\s+bowler|leading\\s+wicket|highest\\s+wicket|purple\\s+cap)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_DOMINANCE = Pattern.compile("\\b(dominat(?:ing|e|es)|momentum|upper\\s+hand|in\\s+control|who\\s+is\\s+(?:ahead|leading|winning|stronger)|advantage)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_TURNING_POINT = Pattern.compile("\\b(turning\\s+point|key\\s+(?:moment|factor|turning)|game\\s+changer|decisive|crucial)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_BATTING_PERF = Pattern.compile("\\b(batting\\s+performance|analys[ei]\\s+(?:the\\s+)?(?:current\\s+)?batting|analyz[ei]\\s+(?:the\\s+)?(?:current\\s+)?batting|how\\s+is\\s+(?:the\\s+)?batting)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_BOWLING_PERF = Pattern.compile("\\b(bowling\\s+performance|analys[ei]\\s+(?:the\\s+)?(?:current\\s+)?bowling|analyz[ei]\\s+(?:the\\s+)?(?:current\\s+)?bowling|how\\s+is\\s+(?:the\\s+)?bowling)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_REQUIRED_RUN_RATE = Pattern.compile("\\b(required\\s+run\\s+rate|rrr|asking\\s+rate|needed\\s+run\\s+rate)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_RUNS_NEEDED = Pattern.compile("\\b(runs?\\s+(?:are\\s+)?(?:needed|required)(?:\\s+to\\s+win)?|how\\s+many\\s+(?:more\\s+)?runs?\\s+(?:to\\s+win|needed|required)|need(?:ed)?\\s+to\\s+win)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_RUN_RATE = Pattern.compile("\\b(run\\s+rate|crr|rr)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_EXTRAS = Pattern.compile("\\b(extras?|wides?|no[\\s-]?balls?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_BOUNDARIES = Pattern.compile("\\b(boundar(?:y|ies)|fours?|4s|sixes?|6s)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_WICKETS = Pattern.compile("\\b(wickets?|dismiss(?:ed|als?)|fall\\s+of\\s+wickets?|run[\\s-]?outs?|who\\s+is\\s+out|who\\s+got\\s+out)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_LAST_BALL = Pattern.compile("\\b(last\\s+ball|previous\\s+ball|latest\\s+ball|latest\\s+delivery|last\\s+delivery|most\\s+recent\\s+ball)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_PARTNERSHIP = Pattern.compile("\\b(partnership)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_LEADERBOARD = Pattern.compile("\\b(leaderboard|prediction\\s+leader|top\\s+fan|points\\s+table)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_SCORE = Pattern.compile("\\b(score|status|summary|who\\s+is\\s+batting|target|need\\s+to\\s+win|chase|chasing)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_OVERS = Pattern.compile("\\b(overs?|how\\s+many\\s+balls|legal\\s+balls)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_VENUE = Pattern.compile("\\b(venue|stadium|where\\s+is|ground)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_TEAMS = Pattern.compile("\\b(teams?|playing\\s+today|who\\s+is\\s+playing)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAT_HOW_MANY_RUNS = Pattern.compile("\\b(how\\s+many\\s+runs|runs\\s+scored|stats?\\s+for|score\\s+of|batting\\s+stats|bowling\\s+stats|wickets?\\s+taken|did\\s+.+\\s+score)\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern PAT_OUT_OF_SCOPE = Pattern.compile(
        "\\b(weather|rain\\s+forecast|forecast|temperature|humidity|pitch\\s+report|pitch\\s+condition|"
            + "ticket|price|salary|net\\s+worth|wife|girlfriend|husband|age|birthday|born|height|"
            + "world\\s+cup|ipl\\s+20|who\\s+will\\s+win|predict\\s+the\\s+winner|prediction\\s+for\\s+winner|"
            + "umpire|referee|toss|commentator|attendance|crowd|bitcoin|stock|president|prime\\s+minister|"
            + "capital\\s+of|recipe|joke|poem|song|movie)\\b",
        Pattern.CASE_INSENSITIVE
    );

    private final MatchRepository matchRepository;
    private final DeliveryRepository deliveryRepository;
    private final MatchStatsService matchStatsService;
    private final PredictionService predictionService;
    private final GroqAiService groqAiService;
    private final ObjectMapper objectMapper;

    public MatchQueryAiService(
        MatchRepository matchRepository,
        DeliveryRepository deliveryRepository,
        MatchStatsService matchStatsService,
        PredictionService predictionService,
        GroqAiService groqAiService,
        ObjectMapper objectMapper
    ) {
        this.matchRepository = matchRepository;
        this.deliveryRepository = deliveryRepository;
        this.matchStatsService = matchStatsService;
        this.predictionService = predictionService;
        this.groqAiService = groqAiService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public AskResponseDto askMatch(String matchId, String questionRaw) {
        Match match = matchRepository.findById(matchId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "Match not found: " + matchId));

        String question = questionRaw.trim();
        MatchStatsService.MatchStatsSnapshot stats = matchStatsService.compute(match);
        List<Delivery> recentDeliveries = deliveryRepository.findByMatchIdOrderBySeqDesc(matchId, PageRequest.of(0, 12));
        List<LeaderboardEntryDto> leaderboard = predictionService.getLeaderboard(matchId);

        // Strict out-of-scope check so neither LLM nor fallback ever fabricates unavailable facts.
        if (PAT_OUT_OF_SCOPE.matcher(question).find()) {
            return new AskResponseDto(matchId, question, REFUSAL, false, groqAiService.isConfigured(),
                List.of("match_state"), Instant.now());
        }

        List<String> sources = new ArrayList<>(List.of("deliveries_sql", "match_state", "player_roster"));
        if (!leaderboard.isEmpty()) {
            sources.add("leaderboard");
        }

        // Compute authoritative SQL-backed answer first (single source of truth).
        VerifiedAnswer verified = resolveFromSql(question, match, stats, recentDeliveries, leaderboard);

        // If the question asks for stats that cannot be mapped to known DB fields, refuse strictly
        // unless Groq is configured AND the snapshot genuinely supports the query.
        if (!groqAiService.isConfigured()) {
            return new AskResponseDto(matchId, question, verified.answer(), verified.grounded(), false, sources, Instant.now());
        }

        // When Groq IS configured, pass pre-computed, sorted SQL rankings and enforce factual verification
        // so small LLMs can never misread an array (e.g. picking Glenn Hughes 26 instead of Cam Green 59).
        if (!verified.grounded() && verified.strictRefusal()) {
            return new AskResponseDto(matchId, question, REFUSAL, false, true, sources, Instant.now());
        }

        try {
            Map<String, Object> snapshot = buildVerifiedSnapshot(match, stats, recentDeliveries, leaderboard, verified);
            String json = objectMapper.writeValueAsString(snapshot);
            Optional<String> aiAnswer = groqAiService.askGrounded(question, json);
            if (aiAnswer.isPresent()) {
                String candidate = aiAnswer.get().trim();
                boolean saysRefusal = candidate.equalsIgnoreCase(REFUSAL)
                    || candidate.toLowerCase(Locale.ROOT).contains("cannot answer that");

                if (verified.grounded() && !saysRefusal && passesFactCheck(candidate, verified)) {
                    return new AskResponseDto(matchId, question, candidate, true, true, sources, Instant.now());
                }
                if (verified.grounded()) {
                    // LLM contradicted or omitted a verified SQL fact (player name or key number) — prefer exact SQL answer.
                    log.warn("Groq answer failed fact-check against SQL snapshot for match '{}' question '{}'; returning verified SQL answer.",
                        matchId, question);
                    return new AskResponseDto(matchId, question, verified.answer(), true, false, sources, Instant.now());
                }
                if (saysRefusal) {
                    return new AskResponseDto(matchId, question, REFUSAL, false, true, sources, Instant.now());
                }
                return new AskResponseDto(matchId, question, candidate, true, true, sources, Instant.now());
            }
        } catch (Exception ex) {
            log.warn("Groq grounded query failed for match {}: {}", matchId, ex.getMessage());
        }

        return new AskResponseDto(matchId, question, verified.answer(), verified.grounded(), false, sources, Instant.now());
    }

    /**
     * Verifies that an LLM-phrased response preserves every required anchor token (exact player name
     * and exact numeric value) derived from PostgreSQL deliveries. Package-visible for unit testing.
     */
    boolean passesFactCheck(String llmAnswer, VerifiedAnswer verified) {
        if (llmAnswer == null || llmAnswer.isBlank()) {
            return false;
        }
        String lower = llmAnswer.toLowerCase(Locale.ROOT);
        for (String token : verified.requiredTokens()) {
            if (token != null && !token.isBlank() && !lower.contains(token.toLowerCase(Locale.ROOT))) {
                return false;
            }
        }
        return true;
    }

    private QueryScope detectScope(String question) {
        if (PAT_INNINGS_1.matcher(question).find()) return QueryScope.INNINGS_1;
        if (PAT_INNINGS_2.matcher(question).find()) return QueryScope.INNINGS_2;
        if (PAT_CURRENT_INNINGS.matcher(question).find()) return QueryScope.CURRENT_INNINGS;
        if (PAT_FULL_MATCH.matcher(question).find()) return QueryScope.FULL_MATCH;
        return QueryScope.FULL_MATCH;
    }

    private String detectTeamFilter(String question, Match match) {
        String lower = question.toLowerCase(Locale.ROOT);
        if (lower.contains(match.getTeamAShort().toLowerCase(Locale.ROOT))
            || lower.contains(match.getTeamAName().toLowerCase(Locale.ROOT))) {
            return match.getTeamAShort();
        }
        if (lower.contains(match.getTeamBShort().toLowerCase(Locale.ROOT))
            || lower.contains(match.getTeamBName().toLowerCase(Locale.ROOT))) {
            return match.getTeamBShort();
        }
        return null;
    }

    private Optional<MatchPlayer> findMentionedRosterPlayer(String question, List<MatchPlayer> roster) {
        String lower = question.toLowerCase(Locale.ROOT);
        for (MatchPlayer p : roster) {
            String full = p.getName().toLowerCase(Locale.ROOT);
            if (lower.contains(full)) {
                return Optional.of(p);
            }
        }
        // Fallback: unique last name match (length >= 4 to avoid accidental word hits)
        List<MatchPlayer> lastNameMatches = new ArrayList<>();
        for (MatchPlayer p : roster) {
            String[] parts = p.getName().trim().split("\\s+");
            if (parts.length >= 2) {
                String last = parts[parts.length - 1];
                if (last.length() >= 4 && Pattern.compile("\\b" + Pattern.quote(last) + "\\b", Pattern.CASE_INSENSITIVE).matcher(question).find()) {
                    lastNameMatches.add(p);
                }
            }
        }
        return lastNameMatches.size() == 1 ? Optional.of(lastNameMatches.get(0)) : Optional.empty();
    }

    VerifiedAnswer resolveFromSql(
        String question,
        Match match,
        MatchStatsService.MatchStatsSnapshot stats,
        List<Delivery> recentDeliveries,
        List<LeaderboardEntryDto> leaderboard
    ) {
        QueryScope scope = detectScope(question);
        String teamFilter = detectTeamFilter(question, match);

        // 0. Match dominance / momentum, turning point, batting/bowling performance, RRR & runs needed
        if (PAT_DOMINANCE.matcher(question).find()) {
            return answerDominance(match, stats);
        }
        if (PAT_TURNING_POINT.matcher(question).find()) {
            return answerTurningPoint(match, stats, recentDeliveries);
        }
        if (PAT_BATTING_PERF.matcher(question).find()) {
            return answerBattingPerformance(match, stats);
        }
        if (PAT_BOWLING_PERF.matcher(question).find()) {
            return answerBowlingPerformance(match, stats);
        }
        if (PAT_REQUIRED_RUN_RATE.matcher(question).find()) {
            return answerRequiredRunRate(match, stats);
        }
        if (PAT_RUNS_NEEDED.matcher(question).find()) {
            return answerRunsNeeded(match, stats);
        }

        // 1. Top scorer (respects full match vs specific/current innings and optional team filter)
        if (PAT_TOP_SCORER.matcher(question).find()) {
            return answerTopScorer(match, stats, scope, teamFilter);
        }

        // 2. Top wicket taker / leading bowler
        if (PAT_TOP_BOWLER.matcher(question).find()) {
            return answerTopBowler(match, stats, scope, teamFilter);
        }

        // 3. Specific player stat lookup (when player is mentioned without asking "top scorer")
        Optional<MatchPlayer> mentionedPlayer = findMentionedRosterPlayer(question, stats.roster());
        if (mentionedPlayer.isPresent()) {
            return answerSpecificPlayer(mentionedPlayer.get(), match, stats, scope, question);
        }
        if (PAT_HOW_MANY_RUNS.matcher(question).find()) {
            // Player asked about is not on this match's roster — refuse instead of inventing!
            return VerifiedAnswer.refusal(true);
        }

        // 4. Extras / wides / no-balls
        if (PAT_EXTRAS.matcher(question).find()) {
            return answerExtras(match, stats, scope);
        }

        // 5. Boundaries (fours / sixes)
        if (PAT_BOUNDARIES.matcher(question).find()) {
            return answerBoundaries(match, stats, scope);
        }

        // 6. Wickets / dismissals (explicitly separates total team wickets, bowler wickets, and run outs)
        if (PAT_WICKETS.matcher(question).find()) {
            return answerWickets(match, stats, scope);
        }

        // 7. Last / latest delivery
        if (PAT_LAST_BALL.matcher(question).find()) {
            if (recentDeliveries.isEmpty()) {
                return VerifiedAnswer.grounded("No deliveries have been bowled yet in this match.");
            }
            Delivery d = recentDeliveries.get(0);
            String msg = String.format(
                "Last delivery (seq #%d, over %s): %s to %s — %s (%d total run%s). Score: %s %d/%d.",
                d.getSeq(), d.getOverLabel(), d.getBowlerName(), d.getBatterName(),
                d.getEventLabel(), d.getTotalRuns(), d.getTotalRuns() == 1 ? "" : "s",
                d.getBattingTeam(), d.getScoreRuns(), d.getScoreWickets()
            );
            return VerifiedAnswer.grounded(msg, String.valueOf(d.getSeq()), d.getBatterName(), d.getBowlerName());
        }

        // 8. Run rate
        if (PAT_RUN_RATE.matcher(question).find()) {
            MatchStatsService.InningsSummary s = summaryForScope(match, stats,
                scope == QueryScope.FULL_MATCH ? QueryScope.CURRENT_INNINGS : scope);
            if (s == null) {
                return VerifiedAnswer.grounded("Innings " + (scope == QueryScope.INNINGS_2 ? 2 : 1) + " has not started yet.");
            }
            String rr = String.format(Locale.US, "%.2f", s.runRate());
            return VerifiedAnswer.grounded(
                String.format("Innings %d run rate for %s is %s runs per over (%d/%d in %s overs).",
                    s.innings(), s.battingTeam(), rr, s.totalRuns(), s.wicketsFallen(), s.overs()),
                rr, s.battingTeam()
            );
        }

        // 9. Partnership
        if (PAT_PARTNERSHIP.matcher(question).find()) {
            return VerifiedAnswer.grounded(
                String.format("The current partnership in innings %d is %d runs off %d legal balls.",
                    match.getInnings(), match.getPartnershipRuns(), match.getPartnershipBalls()),
                String.valueOf(match.getPartnershipRuns())
            );
        }

        // 10. Leaderboard
        if (PAT_LEADERBOARD.matcher(question).find()) {
            if (leaderboard.isEmpty()) {
                return VerifiedAnswer.grounded("No predictions have been scored yet for this match.");
            }
            LeaderboardEntryDto leader = leaderboard.get(0);
            return VerifiedAnswer.grounded(
                String.format("%s leads the prediction leaderboard with %d points (%d exact hits, %d adjacent hits).",
                    leader.name(), leader.totalPoints(), leader.exactHits(), leader.adjacentHits()),
                leader.name(), String.valueOf(leader.totalPoints())
            );
        }

        // 11. Current score / innings summary
        if (PAT_SCORE.matcher(question).find()) {
            return answerScore(match, stats, scope);
        }

        // 12. Overs
        if (PAT_OVERS.matcher(question).find()) {
            MatchStatsService.InningsSummary s = summaryForScope(match, stats,
                scope == QueryScope.FULL_MATCH ? QueryScope.CURRENT_INNINGS : scope);
            if (s == null) {
                return VerifiedAnswer.grounded("That innings has not started yet.");
            }
            return VerifiedAnswer.grounded(
                String.format("Innings %d (%s) is at %s overs (%d legal balls bowled, limit %d overs).",
                    s.innings(), s.battingTeam(), s.overs(), s.legalBalls(), match.getOversLimit()),
                s.overs(), String.valueOf(s.legalBalls())
            );
        }

        // 13. Venue
        if (PAT_VENUE.matcher(question).find()) {
            return VerifiedAnswer.grounded("The match is being played at " + match.getVenue() + ".", match.getVenue());
        }

        // 14. Teams
        if (PAT_TEAMS.matcher(question).find()) {
            return VerifiedAnswer.grounded(
                String.format("%s (%s) vs %s (%s) — %s format.",
                    match.getTeamAName(), match.getTeamAShort(), match.getTeamBName(), match.getTeamBShort(), match.getFormat()),
                match.getTeamAShort(), match.getTeamBShort()
            );
        }

        return VerifiedAnswer.refusal(false);
    }

    private VerifiedAnswer answerTopScorer(Match match, MatchStatsService.MatchStatsSnapshot stats, QueryScope scope, String teamFilter) {
        List<MatchStatsService.BatterAgg> candidates = switch (scope) {
            case INNINGS_1 -> stats.battingForInnings(1);
            case INNINGS_2 -> stats.battingForInnings(2);
            case CURRENT_INNINGS -> stats.currentInningsBattingRanked();
            case FULL_MATCH -> stats.fullMatchBattingRanked();
        };

        if (teamFilter != null) {
            candidates = candidates.stream()
                .filter(b -> b.teamShort().equalsIgnoreCase(teamFilter))
                .toList();
        }

        String scopeLabel = switch (scope) {
            case INNINGS_1 -> "in innings 1";
            case INNINGS_2 -> "in innings 2";
            case CURRENT_INNINGS -> "in the current innings (innings " + match.getInnings() + ")";
            case FULL_MATCH -> stats.fullMatchSummary().inningsPlayed() > 1 ? "overall in the match" : "in the match so far";
        };
        if (teamFilter != null) {
            scopeLabel += " for " + teamFilter;
        }

        if (candidates.isEmpty() || candidates.get(0).runs() == 0) {
            if (scope == QueryScope.INNINGS_2 && !stats.inningsSummaries().containsKey(2)) {
                return VerifiedAnswer.grounded("Innings 2 has not started yet.");
            }
            return VerifiedAnswer.grounded("No runs have been scored yet " + scopeLabel + ".");
        }

        MatchStatsService.BatterAgg top = candidates.get(0);
        List<MatchStatsService.BatterAgg> tied = candidates.stream()
            .filter(b -> b.runs() == top.runs())
            .toList();

        StringBuilder msg = new StringBuilder();
        if (tied.size() > 1) {
            String tiedNames = String.join(", ", tied.stream().map(b -> b.name() + " (" + b.teamShort() + ", " + b.balls() + "b)").toList());
            msg.append(String.format("Top scorer %s is tied at %d runs between: %s.", scopeLabel, top.runs(), tiedNames));
        } else {
            msg.append(String.format(
                "%s (%s) is the top scorer %s with %d runs off %d balls (%d fours, %d sixes, SR %.2f).",
                top.name(), top.teamShort(), scopeLabel, top.runs(), top.balls(),
                top.fours(), top.sixes(), top.strikeRate()
            ));
        }

        List<String> requiredTokens = new ArrayList<>();
        requiredTokens.add(top.name());
        requiredTokens.add(String.valueOf(top.runs()));

        // When asking full match during innings 2, also clearly note the current-innings leader if different
        if (scope == QueryScope.FULL_MATCH && teamFilter == null && stats.fullMatchSummary().inningsPlayed() > 1) {
            List<MatchStatsService.BatterAgg> curr = stats.currentInningsBattingRanked();
            if (!curr.isEmpty() && curr.get(0).runs() > 0 && !Objects.equals(curr.get(0).playerId(), top.playerId())) {
                MatchStatsService.BatterAgg curTop = curr.get(0);
                msg.append(String.format(
                    " Current innings (innings %d) top scorer is %s (%s) with %d runs off %d balls.",
                    match.getInnings(), curTop.name(), curTop.teamShort(), curTop.runs(), curTop.balls()
                ));
                requiredTokens.add(curTop.name());
                requiredTokens.add(String.valueOf(curTop.runs()));
            }
        }

        return VerifiedAnswer.grounded(msg.toString(), requiredTokens.toArray(new String[0]));
    }

    private VerifiedAnswer answerTopBowler(Match match, MatchStatsService.MatchStatsSnapshot stats, QueryScope scope, String teamFilter) {
        List<MatchStatsService.BowlerAgg> candidates = switch (scope) {
            case INNINGS_1 -> stats.bowlingForInnings(1);
            case INNINGS_2 -> stats.bowlingForInnings(2);
            case CURRENT_INNINGS -> stats.currentInningsBowlingRanked();
            case FULL_MATCH -> stats.fullMatchBowlingRanked();
        };

        if (teamFilter != null) {
            candidates = candidates.stream()
                .filter(b -> b.teamShort().equalsIgnoreCase(teamFilter))
                .toList();
        }

        String scopeLabel = switch (scope) {
            case INNINGS_1 -> "in innings 1";
            case INNINGS_2 -> "in innings 2";
            case CURRENT_INNINGS -> "in the current innings (innings " + match.getInnings() + ")";
            case FULL_MATCH -> stats.fullMatchSummary().inningsPlayed() > 1 ? "overall in the match" : "in the match so far";
        };
        if (teamFilter != null) {
            scopeLabel += " for " + teamFilter;
        }

        if (candidates.isEmpty() || candidates.get(0).wicketsTaken() == 0) {
            int runOuts = scope == QueryScope.CURRENT_INNINGS
                ? stats.currentInningsSummary().runOuts()
                : scope == QueryScope.INNINGS_1
                    ? (stats.inningsSummaries().containsKey(1) ? stats.inningsSummaries().get(1).runOuts() : 0)
                    : scope == QueryScope.INNINGS_2
                        ? (stats.inningsSummaries().containsKey(2) ? stats.inningsSummaries().get(2).runOuts() : 0)
                        : stats.fullMatchSummary().runOuts();
            if (runOuts > 0) {
                return VerifiedAnswer.grounded(
                    String.format("No bowler has taken a wicket %s (%d run-out%s recorded, which do not count as bowler wickets).",
                        scopeLabel, runOuts, runOuts == 1 ? "" : "s"),
                    String.valueOf(runOuts)
                );
            }
            return VerifiedAnswer.grounded("No bowler wickets have been taken yet " + scopeLabel + ".");
        }

        MatchStatsService.BowlerAgg top = candidates.get(0);
        String msg = String.format(
            "%s (%s) is the leading wicket-taker %s with %d bowler wicket%s for %d runs in %s overs (economy %.2f).",
            top.name(), top.teamShort(), scopeLabel, top.wicketsTaken(), top.wicketsTaken() == 1 ? "" : "s",
            top.runsConceded(), top.oversBowled(), top.economy()
        );
        return VerifiedAnswer.grounded(msg, top.name(), String.valueOf(top.wicketsTaken()));
    }

    private VerifiedAnswer answerSpecificPlayer(
        MatchPlayer player,
        Match match,
        MatchStatsService.MatchStatsSnapshot stats,
        QueryScope scope,
        String question
    ) {
        boolean askingBowling = Pattern.compile("\\b(wicket|bowl|econ|over)\\b", Pattern.CASE_INSENSITIVE).matcher(question).find();

        if (askingBowling) {
            Optional<MatchStatsService.BowlerAgg> bowl = stats.fullMatchBowlingRanked().stream()
                .filter(b -> Objects.equals(b.playerId(), player.getId()))
                .findFirst();
            if (bowl.isEmpty()) {
                return VerifiedAnswer.grounded(
                    player.getName() + " (" + player.getTeamShort() + ") has not bowled any deliveries in this match yet.",
                    player.getName()
                );
            }
            MatchStatsService.BowlerAgg b = bowl.get();
            return VerifiedAnswer.grounded(
                String.format("%s (%s) has taken %d wicket%s for %d runs in %s overs (economy %.2f).",
                    b.name(), b.teamShort(), b.wicketsTaken(), b.wicketsTaken() == 1 ? "" : "s",
                    b.runsConceded(), b.oversBowled(), b.economy()),
                b.name(), String.valueOf(b.wicketsTaken()), String.valueOf(b.runsConceded())
            );
        }

        List<MatchStatsService.BatterAgg> pool = switch (scope) {
            case INNINGS_1 -> stats.battingForInnings(1);
            case INNINGS_2 -> stats.battingForInnings(2);
            case CURRENT_INNINGS -> stats.currentInningsBattingRanked();
            case FULL_MATCH -> stats.fullMatchBattingRanked();
        };

        Optional<MatchStatsService.BatterAgg> bat = pool.stream()
            .filter(b -> Objects.equals(b.playerId(), player.getId()))
            .findFirst();

        if (bat.isEmpty()) {
            // Check if player batted in a different innings when user specified a scope
            if (scope != QueryScope.FULL_MATCH) {
                Optional<MatchStatsService.BatterAgg> other = stats.fullMatchBattingRanked().stream()
                    .filter(b -> Objects.equals(b.playerId(), player.getId()))
                    .findFirst();
                if (other.isPresent()) {
                    MatchStatsService.BatterAgg b = other.get();
                    return VerifiedAnswer.grounded(
                        String.format("%s (%s) has not batted in the requested innings, but has %d runs off %d balls overall in this match.",
                            b.name(), b.teamShort(), b.runs(), b.balls()),
                        b.name(), String.valueOf(b.runs())
                    );
                }
            }
            return VerifiedAnswer.grounded(
                player.getName() + " (" + player.getTeamShort() + ") has not faced any deliveries in this match yet (0 runs, 0 balls).",
                player.getName()
            );
        }

        MatchStatsService.BatterAgg b = bat.get();
        String status = b.out() ? b.dismissalText() : "not out";
        return VerifiedAnswer.grounded(
            String.format("%s (%s) has scored %d runs off %d balls (%d fours, %d sixes, SR %.2f — %s).",
                b.name(), b.teamShort(), b.runs(), b.balls(), b.fours(), b.sixes(), b.strikeRate(), status),
            b.name(), String.valueOf(b.runs()), String.valueOf(b.balls())
        );
    }

    private VerifiedAnswer answerExtras(Match match, MatchStatsService.MatchStatsSnapshot stats, QueryScope scope) {
        if (scope == QueryScope.FULL_MATCH && stats.fullMatchSummary().inningsPlayed() > 1) {
            MatchStatsService.FullMatchSummary fm = stats.fullMatchSummary();
            MatchStatsService.InningsSummary cur = stats.currentInningsSummary();
            String msg = String.format(
                "Full match extras: %d (%d wide runs, %d no-ball penalty runs across %d no-ball%s). Current innings (%s): %d extras (%d wide runs, %d no-ball penalty runs).",
                fm.extras(), fm.wideRuns(), fm.noBallRuns(), fm.noBallCount(), fm.noBallCount() == 1 ? "" : "s",
                cur.battingTeam(), cur.extras(), cur.wideRuns(), cur.noBallRuns()
            );
            return VerifiedAnswer.grounded(msg, String.valueOf(fm.extras()), String.valueOf(cur.extras()));
        }
        MatchStatsService.InningsSummary s = summaryForScope(match, stats,
            scope == QueryScope.FULL_MATCH ? QueryScope.CURRENT_INNINGS : scope);
        if (s == null) {
            return VerifiedAnswer.grounded("That innings has not started yet.");
        }
        String msg = String.format(
            "In innings %d, %s has conceded %d extras (%d wide runs and %d no-ball penalty runs across %d no-ball%s).",
            s.innings(), s.bowlingTeam(), s.extras(), s.wideRuns(), s.noBallRuns(), s.noBallCount(), s.noBallCount() == 1 ? "" : "s"
        );
        return VerifiedAnswer.grounded(msg, String.valueOf(s.extras()), String.valueOf(s.wideRuns()), String.valueOf(s.noBallRuns()));
    }

    private VerifiedAnswer answerBoundaries(Match match, MatchStatsService.MatchStatsSnapshot stats, QueryScope scope) {
        if (scope == QueryScope.FULL_MATCH && stats.fullMatchSummary().inningsPlayed() > 1) {
            MatchStatsService.FullMatchSummary fm = stats.fullMatchSummary();
            MatchStatsService.InningsSummary cur = stats.currentInningsSummary();
            String msg = String.format(
                "Full match boundaries: %d fours and %d sixes (%d total). Current innings (%s): %d fours and %d sixes.",
                fm.fours(), fm.sixes(), fm.fours() + fm.sixes(),
                cur.battingTeam(), cur.fours(), cur.sixes()
            );
            return VerifiedAnswer.grounded(msg, String.valueOf(fm.fours()), String.valueOf(fm.sixes()));
        }
        MatchStatsService.InningsSummary s = summaryForScope(match, stats,
            scope == QueryScope.FULL_MATCH ? QueryScope.CURRENT_INNINGS : scope);
        if (s == null) {
            return VerifiedAnswer.grounded("That innings has not started yet.");
        }
        String msg = String.format(
            "In innings %d, %s has hit %d fours and %d sixes (%d total boundaries).",
            s.innings(), s.battingTeam(), s.fours(), s.sixes(), s.fours() + s.sixes()
        );
        return VerifiedAnswer.grounded(msg, String.valueOf(s.fours()), String.valueOf(s.sixes()));
    }

    private VerifiedAnswer answerWickets(Match match, MatchStatsService.MatchStatsSnapshot stats, QueryScope scope) {
        if (scope == QueryScope.FULL_MATCH && stats.fullMatchSummary().inningsPlayed() > 1) {
            MatchStatsService.FullMatchSummary fm = stats.fullMatchSummary();
            MatchStatsService.InningsSummary cur = stats.currentInningsSummary();
            String msg = String.format(
                "Full match wickets fallen: %d (%d credited to bowlers, %d run-out%s). Current innings (%s): %d wickets fallen (%d bowler wickets, %d run-out%s).",
                fm.wicketsFallen(), fm.bowlerWickets(), fm.runOuts(), fm.runOuts() == 1 ? "" : "s",
                cur.battingTeam(), cur.wicketsFallen(), cur.bowlerWickets(), cur.runOuts(), cur.runOuts() == 1 ? "" : "s"
            );
            return VerifiedAnswer.grounded(msg, String.valueOf(fm.wicketsFallen()), String.valueOf(fm.bowlerWickets()));
        }
        MatchStatsService.InningsSummary s = summaryForScope(match, stats,
            scope == QueryScope.FULL_MATCH ? QueryScope.CURRENT_INNINGS : scope);
        if (s == null) {
            return VerifiedAnswer.grounded("That innings has not started yet.");
        }
        List<MatchStatsService.WicketRecord> wk = stats.wicketsForInnings(s.innings());
        if (wk.isEmpty()) {
            return VerifiedAnswer.grounded("No wickets have fallen yet in innings " + s.innings() + ".");
        }
        String details = wk.stream()
            .map(w -> w.dismissedPlayer() + " (" + w.wicketType() + ("RUN_OUT".equals(w.wicketType()) ? "" : " b " + w.bowlerName()) + ", " + w.overLabel() + ")")
            .reduce((a, b) -> a + "; " + b).orElse("");
        String msg = String.format(
            "In innings %d, %d wicket(s) fallen (%d bowler wicket(s), %d run-out(s)): %s.",
            s.innings(), s.wicketsFallen(), s.bowlerWickets(), s.runOuts(), details
        );
        return VerifiedAnswer.grounded(msg, String.valueOf(s.wicketsFallen()), String.valueOf(s.bowlerWickets()));
    }

    private VerifiedAnswer answerScore(Match match, MatchStatsService.MatchStatsSnapshot stats, QueryScope scope) {
        if (scope == QueryScope.INNINGS_1 || scope == QueryScope.INNINGS_2) {
            MatchStatsService.InningsSummary s = summaryForScope(match, stats, scope);
            if (s == null) {
                return VerifiedAnswer.grounded("Innings " + (scope == QueryScope.INNINGS_2 ? 2 : 1) + " has not started yet.");
            }
            return VerifiedAnswer.grounded(
                String.format("Innings %d: %s %d/%d in %s overs (RR %.2f, extras %d).",
                    s.innings(), s.battingTeam(), s.totalRuns(), s.wicketsFallen(), s.overs(), s.runRate(), s.extras()),
                s.battingTeam(), s.totalRuns() + "/" + s.wicketsFallen()
            );
        }

        MatchStatsService.InningsSummary cur = stats.currentInningsSummary();
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Current score (innings %d): %s %d/%d in %s overs (RR %.2f) against %s.",
            cur.innings(), cur.battingTeam(), cur.totalRuns(), cur.wicketsFallen(), cur.overs(), cur.runRate(), cur.bowlingTeam()));
        if (stats.inningsSummaries().containsKey(1) && cur.innings() == 2) {
            MatchStatsService.InningsSummary inn1 = stats.inningsSummaries().get(1);
            sb.append(String.format(" Innings 1: %s %d/%d (%s).",
                inn1.battingTeam(), inn1.totalRuns(), inn1.wicketsFallen(), inn1.overs()));
        }
        if (match.getTargetRuns() != null && cur.innings() == 2) {
            int needed = Math.max(0, match.getTargetRuns() - cur.totalRuns());
            sb.append(String.format(" Target: %d (%d needed).", match.getTargetRuns(), needed));
        }
        return VerifiedAnswer.grounded(sb.toString(), cur.battingTeam(), cur.totalRuns() + "/" + cur.wicketsFallen());
    }

    private VerifiedAnswer answerDominance(Match match, MatchStatsService.MatchStatsSnapshot stats) {
        if (stats.fullMatchSummary().legalBalls() == 0 && stats.fullMatchSummary().totalRuns() == 0) {
            return VerifiedAnswer.grounded(
                String.format("No deliveries have been bowled yet between %s and %s, so neither side is dominating yet.",
                    match.getTeamAShort(), match.getTeamBShort()),
                match.getTeamAShort(), match.getTeamBShort()
            );
        }

        MatchStatsService.InningsSummary cur = stats.currentInningsSummary();
        int wicketsRemaining = Math.max(0, 10 - cur.wicketsFallen());
        int ballsRemaining = Math.max(0, match.getOversLimit() * 6 - cur.legalBalls());
        String scoreToken = cur.totalRuns() + "/" + cur.wicketsFallen();

        if ("COMPLETED".equalsIgnoreCase(match.getStatus()) && match.getResultText() != null && !match.getResultText().isBlank()) {
            return VerifiedAnswer.grounded(
                String.format("Match completed: %s. Final current-innings score: %s %s in %s overs.",
                    match.getResultText(), cur.battingTeam(), scoreToken, cur.overs()),
                cur.battingTeam(), scoreToken
            );
        }

        List<MatchStatsService.BatterAgg> curBatters = stats.currentInningsBattingRanked();
        List<MatchStatsService.BowlerAgg> curBowlers = stats.currentInningsBowlingRanked();
        String topBatNote = (!curBatters.isEmpty() && curBatters.get(0).runs() > 0)
            ? String.format(" Top batter: %s (%d off %db).", curBatters.get(0).name(), curBatters.get(0).runs(), curBatters.get(0).balls())
            : "";
        String topBowlNote = (!curBowlers.isEmpty() && curBowlers.get(0).wicketsTaken() > 0)
            ? String.format(" Top bowler: %s (%d/%d).", curBowlers.get(0).name(), curBowlers.get(0).wicketsTaken(), curBowlers.get(0).runsConceded())
            : "";

        if (cur.innings() == 2 && match.getTargetRuns() != null) {
            int runsNeeded = Math.max(0, match.getTargetRuns() - cur.totalRuns());
            if (runsNeeded == 0) {
                return VerifiedAnswer.grounded(
                    String.format("%s is dominating and has reached the target of %d at %s in %s overs (%d wickets in hand).",
                        cur.battingTeam(), match.getTargetRuns(), scoreToken, cur.overs(), wicketsRemaining),
                    cur.battingTeam(), scoreToken
                );
            }
            if (ballsRemaining == 0) {
                return VerifiedAnswer.grounded(
                    String.format("%s is in control as %s finished at %s in %s overs, %d runs short of the %d target.",
                        cur.bowlingTeam(), cur.battingTeam(), scoreToken, cur.overs(), runsNeeded, match.getTargetRuns()),
                    cur.battingTeam(), scoreToken
                );
            }
            double rrr = computeRequiredRunRate(runsNeeded, ballsRemaining);
            double crr = cur.runRate();
            String assessment;
            if (wicketsRemaining <= 3 || rrr - crr > 2.5) {
                assessment = cur.bowlingTeam() + " currently holds the upper hand";
            } else if (crr >= rrr && wicketsRemaining >= 5) {
                assessment = cur.battingTeam() + " is currently dominating the chase";
            } else {
                assessment = "The match is evenly poised";
            }
            String msg = String.format(
                "%s: %s is %s in %s overs chasing %d (%d needed off %d balls; CRR %.2f vs RRR %.2f, %d wickets in hand).%s%s",
                assessment, cur.battingTeam(), scoreToken, cur.overs(), match.getTargetRuns(),
                runsNeeded, ballsRemaining, crr, rrr, wicketsRemaining, topBatNote, topBowlNote
            );
            return VerifiedAnswer.grounded(msg, cur.battingTeam(), scoreToken);
        }

        // Innings 1 assessment
        String assessment;
        if (cur.legalBalls() < 12 && cur.wicketsFallen() == 0 && cur.totalRuns() < 15) {
            assessment = "It is still early in innings 1 with no clear dominance yet";
        } else if (cur.wicketsFallen() >= 4 || (cur.wicketsFallen() >= 3 && cur.runRate() < 7.0)) {
            assessment = cur.bowlingTeam() + " currently holds the upper hand with key wickets";
        } else if (cur.runRate() >= 8.5 && cur.wicketsFallen() <= 3) {
            assessment = cur.battingTeam() + " is currently dominating with a strong scoring rate";
        } else {
            assessment = "Innings 1 is evenly balanced";
        }
        String msg = String.format(
            "%s: %s is %s in %s overs (RR %.2f, %d wickets remaining).%s%s",
            assessment, cur.battingTeam(), scoreToken, cur.overs(), cur.runRate(), wicketsRemaining, topBatNote, topBowlNote
        );
        return VerifiedAnswer.grounded(msg, cur.battingTeam(), scoreToken);
    }

    private VerifiedAnswer answerRequiredRunRate(Match match, MatchStatsService.MatchStatsSnapshot stats) {
        MatchStatsService.InningsSummary cur = stats.currentInningsSummary();
        if (cur.innings() < 2 || match.getTargetRuns() == null) {
            return VerifiedAnswer.grounded(
                String.format("Required run rate is not applicable yet because %s is batting in innings 1 and no target has been set (current RR %.2f).",
                    cur.battingTeam(), cur.runRate()),
                cur.battingTeam()
            );
        }
        int runsNeeded = Math.max(0, match.getTargetRuns() - cur.totalRuns());
        int ballsRemaining = Math.max(0, match.getOversLimit() * 6 - cur.legalBalls());
        if (runsNeeded == 0) {
            return VerifiedAnswer.grounded(
                String.format("%s (%d/%d) has already reached the target of %d.",
                    cur.battingTeam(), cur.totalRuns(), cur.wicketsFallen(), match.getTargetRuns()),
                cur.battingTeam(), String.valueOf(match.getTargetRuns())
            );
        }
        if (ballsRemaining == 0) {
            return VerifiedAnswer.grounded(
                String.format("No balls remain in innings 2; %s (%d/%d) needed %d more runs to reach the target of %d.",
                    cur.battingTeam(), cur.totalRuns(), cur.wicketsFallen(), runsNeeded, match.getTargetRuns()),
                cur.battingTeam(), String.valueOf(runsNeeded)
            );
        }
        double rrr = computeRequiredRunRate(runsNeeded, ballsRemaining);
        String rrrStr = String.format(Locale.US, "%.2f", rrr);
        return VerifiedAnswer.grounded(
            String.format("Required run rate for %s is %s runs per over (%d runs needed off %d balls to reach %d; current RR is %.2f).",
                cur.battingTeam(), rrrStr, runsNeeded, ballsRemaining, match.getTargetRuns(), cur.runRate()),
            rrrStr, String.valueOf(runsNeeded), cur.battingTeam()
        );
    }

    private VerifiedAnswer answerRunsNeeded(Match match, MatchStatsService.MatchStatsSnapshot stats) {
        MatchStatsService.InningsSummary cur = stats.currentInningsSummary();
        if (cur.innings() < 2 || match.getTargetRuns() == null) {
            return VerifiedAnswer.grounded(
                String.format("No target has been set yet because the match is in innings 1 (%s is %d/%d in %s overs).",
                    cur.battingTeam(), cur.totalRuns(), cur.wicketsFallen(), cur.overs()),
                cur.battingTeam()
            );
        }
        int runsNeeded = Math.max(0, match.getTargetRuns() - cur.totalRuns());
        int ballsRemaining = Math.max(0, match.getOversLimit() * 6 - cur.legalBalls());
        if (runsNeeded == 0) {
            return VerifiedAnswer.grounded(
                String.format("%s has already reached the target of %d (%d/%d in %s overs).",
                    cur.battingTeam(), match.getTargetRuns(), cur.totalRuns(), cur.wicketsFallen(), cur.overs()),
                cur.battingTeam(), String.valueOf(match.getTargetRuns())
            );
        }
        return VerifiedAnswer.grounded(
            String.format("%s needs %d more run%s off %d remaining ball%s to reach the target of %d (currently %d/%d in %s overs).",
                cur.battingTeam(), runsNeeded, runsNeeded == 1 ? "" : "s",
                ballsRemaining, ballsRemaining == 1 ? "" : "s",
                match.getTargetRuns(), cur.totalRuns(), cur.wicketsFallen(), cur.overs()),
            cur.battingTeam(), String.valueOf(runsNeeded)
        );
    }

    private VerifiedAnswer answerTurningPoint(Match match, MatchStatsService.MatchStatsSnapshot stats, List<Delivery> recentDeliveries) {
        if (stats.fullMatchSummary().legalBalls() == 0 && stats.fullMatchSummary().totalRuns() == 0) {
            return VerifiedAnswer.grounded(
                "No deliveries have been bowled yet, so no turning point has occurred.",
                match.getTeamAShort()
            );
        }
        MatchStatsService.InningsSummary cur = stats.currentInningsSummary();
        String scoreToken = cur.totalRuns() + "/" + cur.wicketsFallen();
        int wicketsRemaining = Math.max(0, 10 - cur.wicketsFallen());
        int ballsRemaining = Math.max(0, match.getOversLimit() * 6 - cur.legalBalls());

        StringBuilder sb = new StringBuilder();
        if (cur.innings() == 2 && match.getTargetRuns() != null) {
            int runsNeeded = Math.max(0, match.getTargetRuns() - cur.totalRuns());
            double rrr = ballsRemaining > 0 ? computeRequiredRunRate(runsNeeded, ballsRemaining) : 0.0;
            sb.append(String.format(
                "With %s at %s (%s overs) needing %d runs off %d balls (CRR %.2f, RRR %.2f, %d wickets left), ",
                cur.battingTeam(), scoreToken, cur.overs(), runsNeeded, ballsRemaining, cur.runRate(), rrr, wicketsRemaining
            ));
            if (wicketsRemaining <= 3) {
                sb.append("breaking through the remaining lower order or surviving the next few overs is the key turning point.");
            } else if (rrr > cur.runRate() + 1.5) {
                sb.append("accelerating the scoring rate without losing wickets is the key turning point.");
            } else {
                sb.append("a quick cluster of wickets by " + cur.bowlingTeam() + " or sustaining the current partnership (" + match.getPartnershipRuns() + " runs) could decide the chase.");
            }
        } else {
            sb.append(String.format(
                "In innings 1, %s is %s in %s overs (RR %.2f) with a current partnership of %d runs off %d balls. ",
                cur.battingTeam(), scoreToken, cur.overs(), cur.runRate(), match.getPartnershipRuns(), match.getPartnershipBalls()
            ));
            List<MatchStatsService.WicketRecord> wickets = stats.wicketsForInnings(cur.innings());
            if (!wickets.isEmpty()) {
                MatchStatsService.WicketRecord latestWicket = wickets.get(wickets.size() - 1);
                sb.append(String.format("Latest breakthrough: %s (%s, %s); further wickets or death-over acceleration will be decisive.",
                    latestWicket.dismissedPlayer(), latestWicket.wicketType(), latestWicket.overLabel()));
            } else {
                sb.append("An early breakthrough for " + cur.bowlingTeam() + " or a strong platform from the openers will be decisive.");
            }
        }
        return VerifiedAnswer.grounded(sb.toString(), cur.battingTeam(), scoreToken);
    }

    private VerifiedAnswer answerBattingPerformance(Match match, MatchStatsService.MatchStatsSnapshot stats) {
        MatchStatsService.InningsSummary cur = stats.currentInningsSummary();
        String scoreToken = cur.totalRuns() + "/" + cur.wicketsFallen();
        if (cur.legalBalls() == 0 && cur.totalRuns() == 0) {
            return VerifiedAnswer.grounded(
                String.format("%s has not faced any deliveries yet in innings %d.", cur.battingTeam(), cur.innings()),
                cur.battingTeam()
            );
        }
        List<MatchStatsService.BatterAgg> ranked = stats.currentInningsBattingRanked();
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(
            "%s is %s in %s overs (RR %.2f, %d fours, %d sixes; current partnership %d off %db).",
            cur.battingTeam(), scoreToken, cur.overs(), cur.runRate(), cur.fours(), cur.sixes(),
            match.getPartnershipRuns(), match.getPartnershipBalls()
        ));
        if (!ranked.isEmpty()) {
            MatchStatsService.BatterAgg b1 = ranked.get(0);
            sb.append(String.format(" Leading batter: %s %d (%db, SR %.2f).", b1.name(), b1.runs(), b1.balls(), b1.strikeRate()));
            if (ranked.size() > 1 && ranked.get(1).runs() > 0) {
                MatchStatsService.BatterAgg b2 = ranked.get(1);
                sb.append(String.format(" Next: %s %d (%db).", b2.name(), b2.runs(), b2.balls()));
            }
        }
        return VerifiedAnswer.grounded(sb.toString(), cur.battingTeam(), scoreToken);
    }

    private VerifiedAnswer answerBowlingPerformance(Match match, MatchStatsService.MatchStatsSnapshot stats) {
        MatchStatsService.InningsSummary cur = stats.currentInningsSummary();
        if (cur.legalBalls() == 0 && cur.totalRuns() == 0) {
            return VerifiedAnswer.grounded(
                String.format("%s has not bowled any deliveries yet in innings %d.", cur.bowlingTeam(), cur.innings()),
                cur.bowlingTeam()
            );
        }
        List<MatchStatsService.BowlerAgg> ranked = stats.currentInningsBowlingRanked();
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(
            "%s has conceded %d runs in %s overs (economy %.2f) and taken %d bowler wicket%s (%d extras).",
            cur.bowlingTeam(), cur.totalRuns(), cur.overs(), cur.runRate(), cur.bowlerWickets(),
            cur.bowlerWickets() == 1 ? "" : "s", cur.extras()
        ));
        if (!ranked.isEmpty()) {
            MatchStatsService.BowlerAgg b1 = ranked.get(0);
            sb.append(String.format(" Top bowler: %s (%d/%d in %s ov, econ %.2f).",
                b1.name(), b1.wicketsTaken(), b1.runsConceded(), b1.oversBowled(), b1.economy()));
        }
        return VerifiedAnswer.grounded(sb.toString(), cur.bowlingTeam(), String.valueOf(cur.totalRuns()));
    }

    private static double computeRequiredRunRate(int runsNeeded, int ballsRemaining) {
        if (ballsRemaining <= 0) {
            return 0.0;
        }
        return Math.round((runsNeeded / (ballsRemaining / 6.0)) * 100.0) / 100.0;
    }

    private MatchStatsService.InningsSummary summaryForScope(Match match, MatchStatsService.MatchStatsSnapshot stats, QueryScope scope) {
        return switch (scope) {
            case INNINGS_1 -> stats.inningsSummaries().get(1);
            case INNINGS_2 -> stats.inningsSummaries().get(2);
            default -> stats.currentInningsSummary();
        };
    }

    private Map<String, Object> buildVerifiedSnapshot(
        Match match,
        MatchStatsService.MatchStatsSnapshot stats,
        List<Delivery> recentDeliveries,
        List<LeaderboardEntryDto> leaderboard,
        VerifiedAnswer verified
    ) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("matchId", match.getId());
        m.put("title", match.getTitle());
        m.put("venue", match.getVenue());
        m.put("format", match.getFormat());
        m.put("status", match.getStatus());
        m.put("oversLimit", match.getOversLimit());
        m.put("currentInnings", match.getInnings());
        m.put("targetRuns", match.getTargetRuns());
        if (match.getResultText() != null && !match.getResultText().isBlank()) {
            m.put("resultText", match.getResultText());
        }
        MatchStatsService.InningsSummary cur = stats.currentInningsSummary();
        m.put("wicketsRemaining", Math.max(0, 10 - cur.wicketsFallen()));
        int ballsRemaining = Math.max(0, match.getOversLimit() * 6 - cur.legalBalls());
        m.put("ballsRemaining", ballsRemaining);
        if (match.getInnings() == 2 && match.getTargetRuns() != null) {
            int runsNeeded = Math.max(0, match.getTargetRuns() - cur.totalRuns());
            m.put("runsNeededToWin", runsNeeded);
            if (ballsRemaining > 0) {
                m.put("requiredRunRate", computeRequiredRunRate(runsNeeded, ballsRemaining));
            }
        }

        // Pre-computed authoritative answer so LLM never misreads unsorted arrays
        if (verified.grounded()) {
            m.put("verifiedSqlAnswer", verified.answer());
        }

        // Pre-computed leaders for BOTH full match and current innings
        m.put("topScorerFullMatch", stats.fullMatchBattingRanked().isEmpty() ? null : batterMap(stats.fullMatchBattingRanked().get(0)));
        m.put("topScorerCurrentInnings", stats.currentInningsBattingRanked().isEmpty() ? null : batterMap(stats.currentInningsBattingRanked().get(0)));
        m.put("topWicketTakerFullMatch", stats.fullMatchBowlingRanked().isEmpty() ? null : bowlerMap(stats.fullMatchBowlingRanked().get(0)));
        m.put("topWicketTakerCurrentInnings", stats.currentInningsBowlingRanked().isEmpty() ? null : bowlerMap(stats.currentInningsBowlingRanked().get(0)));

        m.put("fullMatchSummary", stats.fullMatchSummary());
        m.put("inningsSummaries", stats.inningsSummaries().values());

        // Sorted DESC by runs / wickets
        m.put("fullMatchBattingRanked", stats.fullMatchBattingRanked().stream().map(this::batterMap).toList());
        m.put("currentInningsBattingRanked", stats.currentInningsBattingRanked().stream().map(this::batterMap).toList());
        m.put("fullMatchBowlingRanked", stats.fullMatchBowlingRanked().stream().map(this::bowlerMap).toList());
        m.put("currentInningsBowlingRanked", stats.currentInningsBowlingRanked().stream().map(this::bowlerMap).toList());

        m.put("recentBalls", recentDeliveries.stream().limit(8).map(d -> Map.of(
            "seq", d.getSeq(),
            "innings", d.getInnings(),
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

    private Map<String, Object> batterMap(MatchStatsService.BatterAgg b) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", b.name());
        map.put("team", b.teamShort());
        map.put("innings", b.innings() == 0 ? "all" : b.innings());
        map.put("runs", b.runs());
        map.put("balls", b.balls());
        map.put("fours", b.fours());
        map.put("sixes", b.sixes());
        map.put("strikeRate", b.strikeRate());
        map.put("out", b.out());
        return map;
    }

    private Map<String, Object> bowlerMap(MatchStatsService.BowlerAgg b) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", b.name());
        map.put("team", b.teamShort());
        map.put("innings", b.innings() == 0 ? "all" : b.innings());
        map.put("overs", b.oversBowled());
        map.put("runsConceded", b.runsConceded());
        map.put("wickets", b.wicketsTaken());
        map.put("economy", b.economy());
        return map;
    }

    enum QueryScope {
        FULL_MATCH,
        CURRENT_INNINGS,
        INNINGS_1,
        INNINGS_2
    }

    record VerifiedAnswer(String answer, boolean grounded, boolean strictRefusal, List<String> requiredTokens) {
        static VerifiedAnswer grounded(String answer, String... requiredTokens) {
            return new VerifiedAnswer(answer, true, false, Arrays.asList(requiredTokens));
        }

        static VerifiedAnswer refusal(boolean strict) {
            return new VerifiedAnswer(REFUSAL, false, strict, List.of());
        }
    }
}
