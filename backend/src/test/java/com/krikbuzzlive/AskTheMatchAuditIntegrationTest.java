package com.krikbuzzlive;

import com.krikbuzzlive.dto.AskRequest;
import com.krikbuzzlive.dto.AskResponseDto;
import com.krikbuzzlive.dto.MatchDetailDto;
import com.krikbuzzlive.dto.PlayerStatDto;
import com.krikbuzzlive.entity.Delivery;
import com.krikbuzzlive.entity.Match;
import com.krikbuzzlive.entity.MatchPlayer;
import com.krikbuzzlive.repository.DeliveryRepository;
import com.krikbuzzlive.repository.MatchPlayerRepository;
import com.krikbuzzlive.repository.MatchRepository;
import com.krikbuzzlive.service.GroqAiService;
import com.krikbuzzlive.service.MatchQueryAiService;
import com.krikbuzzlive.service.MatchStatsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AskTheMatchAuditIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private MatchRepository matchRepository;

    @Autowired
    private MatchPlayerRepository playerRepository;

    @Autowired
    private DeliveryRepository deliveryRepository;

    @Autowired
    private MatchStatsService matchStatsService;

    @Autowired
    private com.krikbuzzlive.service.PredictionService predictionService;

    @Autowired
    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private AskResponseDto ask(String matchId, String question) {
        ResponseEntity<AskResponseDto> resp = rest.postForEntity(
            url("/api/matches/" + matchId + "/ask"),
            new AskRequest(question),
            AskResponseDto.class
        );
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        assertNotNull(resp.getBody());
        return resp.getBody();
    }

    private void seedControlledAuditMatch(String matchId, int inn1TopRuns, int glennRuns, int camRuns) {
        deliveryRepository.deleteAll(deliveryRepository.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(matchId, 0));
        playerRepository.deleteAll(playerRepository.findByMatchIdOrderByTeamShortAscBattingOrderAsc(matchId));
        matchRepository.findById(matchId).ifPresent(matchRepository::delete);

        Match match = new Match();
        match.setId(matchId);
        match.setTitle("Mumbai Mavericks vs Bengaluru Blazers");
        match.setVenue("Wankhede Audit Ground");
        match.setFormat("T20");
        match.setOversLimit(20);
        match.setTeamAName("Mumbai Mavericks");
        match.setTeamAShort("MMV");
        match.setTeamAColor("#00E676");
        match.setTeamBName("Bengaluru Blazers");
        match.setTeamBShort("BLZ");
        match.setTeamBColor("#38BDF8");
        match.setStatus("LIVE");
        match.setCycle(2); // Also verifies cycle scoping ignores any cycle=1 rows!
        match.setInnings(2);
        match.setBattingTeam("BLZ");
        match.setBowlingTeam("MMV");
        match.setUpdatedAt(Instant.now());
        matchRepository.saveAndFlush(match);

        List<MatchPlayer> squad = List.of(
            new MatchPlayer(matchId, "MMV", "Rohan Sharma", "BAT", 1),
            new MatchPlayer(matchId, "MMV", "Surya Nair", "BAT", 2),
            new MatchPlayer(matchId, "MMV", "Jasprit Singh", "BOWL", 3),
            new MatchPlayer(matchId, "MMV", "Trent Miller", "BOWL", 4),
            new MatchPlayer(matchId, "BLZ", "Glenn Hughes", "AR", 4),
            new MatchPlayer(matchId, "BLZ", "Cam Green", "AR", 6),
            new MatchPlayer(matchId, "BLZ", "Bench Player", "BAT", 7),
            new MatchPlayer(matchId, "BLZ", "Mohammad Siraj", "BOWL", 8)
        );
        playerRepository.saveAllAndFlush(squad);

        Map<String, MatchPlayer> byName = squad.stream()
            .collect(Collectors.toMap(MatchPlayer::getName, Function.identity()));

        int seq = 0;

        // Add stale old-cycle (cycle=1) noise delivery with huge runs to prove cycle scoping works!
        addDelivery(matchId, ++seq, 1, 1, 1, 1, "0.1", "BLZ", "MMV",
            byName.get("Glenn Hughes"), byName.get("Jasprit Singh"),
            99, 0, null, false, null, "6", 99, 0, "0.1");

        // Innings 1 (MMV batting vs BLZ bowling):
        // Rohan Sharma scores inn1TopRuns (via 6s & remaining), Surya Nair gets RUN_OUT (not bowler wicket!)
        int inn1Runs = 0;
        int inn1Legal = 0;
        int inn1Wickets = 0;

        // Ball 1: Rohan Sharma hits inn1TopRuns
        addDelivery(matchId, ++seq, 2, 1, 1, ++inn1Legal, "0." + inn1Legal, "MMV", "BLZ",
            byName.get("Rohan Sharma"), byName.get("Mohammad Siraj"),
            inn1TopRuns, 0, null, false, null, "4", (inn1Runs += inn1TopRuns), inn1Wickets, "0." + inn1Legal);

        // Ball 2: Wide (1 extra run, illegal -> ballsFaced NOT incremented)
        addDelivery(matchId, ++seq, 2, 1, 1, inn1Legal, "0." + inn1Legal, "MMV", "BLZ",
            byName.get("Surya Nair"), byName.get("Mohammad Siraj"),
            0, 1, "WIDE", false, null, "WD", (inn1Runs += 1), inn1Wickets, "0." + inn1Legal);

        // Ball 3: No-ball with 4 off bat (1 extra run + 4 bat runs, illegal -> legalBalls NOT incremented)
        addDelivery(matchId, ++seq, 2, 1, 1, inn1Legal, "0." + inn1Legal, "MMV", "BLZ",
            byName.get("Surya Nair"), byName.get("Mohammad Siraj"),
            4, 1, "NO_BALL", false, null, "NB", (inn1Runs += 5), inn1Wickets, "0." + inn1Legal);

        // Ball 4: RUN_OUT of Surya Nair (counts as team wicket, NOT bowler wicket!)
        addDelivery(matchId, ++seq, 2, 1, 1, ++inn1Legal, "0." + inn1Legal, "MMV", "BLZ",
            byName.get("Surya Nair"), byName.get("Mohammad Siraj"),
            0, 0, null, true, "RUN_OUT", "W", inn1Runs, ++inn1Wickets, "0." + inn1Legal);

        // Ball 5: CAUGHT dismissal of Rohan Sharma (counts as team wicket AND bowler wicket!)
        addDelivery(matchId, ++seq, 2, 1, 1, ++inn1Legal, "0." + inn1Legal, "MMV", "BLZ",
            byName.get("Rohan Sharma"), byName.get("Mohammad Siraj"),
            0, 0, null, true, "CAUGHT", "W", inn1Runs, ++inn1Wickets, "0." + inn1Legal);

        // Innings 2 (BLZ batting vs MMV bowling):
        // Glenn Hughes (batting_order=4) scores 26; Cam Green (batting_order=6) scores 59!
        int inn2Runs = 0;
        int inn2Legal = 0;
        int inn2Wickets = 0;

        addDelivery(matchId, ++seq, 2, 2, 1, ++inn2Legal, "0." + inn2Legal, "BLZ", "MMV",
            byName.get("Glenn Hughes"), byName.get("Jasprit Singh"),
            glennRuns, 0, null, false, null, "4", (inn2Runs += glennRuns), inn2Wickets, "0." + inn2Legal);

        // Wide + No-ball in Innings 2
        addDelivery(matchId, ++seq, 2, 2, 1, inn2Legal, "0." + inn2Legal, "BLZ", "MMV",
            byName.get("Glenn Hughes"), byName.get("Jasprit Singh"),
            0, 1, "WIDE", false, null, "WD", (inn2Runs += 1), inn2Wickets, "0." + inn2Legal);

        addDelivery(matchId, ++seq, 2, 2, 1, inn2Legal, "0." + inn2Legal, "BLZ", "MMV",
            byName.get("Cam Green"), byName.get("Trent Miller"),
            0, 1, "NO_BALL", false, null, "NB", (inn2Runs += 1), inn2Wickets, "0." + inn2Legal);

        // Cam Green scores 59 runs split into realistic deliveries (6+6+6+6+6+6+6+6+4+4+3 = 59)
        int remaining = camRuns;
        while (remaining > 0) {
            int hit = remaining >= 6 ? 6 : remaining >= 4 ? 4 : remaining;
            remaining -= hit;
            addDelivery(matchId, ++seq, 2, 2, 1, ++inn2Legal, "0." + inn2Legal, "BLZ", "MMV",
                byName.get("Cam Green"), byName.get("Trent Miller"),
                hit, 0, null, false, null, String.valueOf(hit), (inn2Runs += hit), inn2Wickets,
                MatchStatsService.formatOvers(inn2Legal));
        }

        // One bowler wicket (BOWLED) in innings 2: Glenn Hughes bowled by Jasprit Singh
        addDelivery(matchId, ++seq, 2, 2, 1, ++inn2Legal, "0." + inn2Legal, "BLZ", "MMV",
            byName.get("Glenn Hughes"), byName.get("Jasprit Singh"),
            0, 0, null, true, "BOWLED", "W", inn2Runs, ++inn2Wickets, MatchStatsService.formatOvers(inn2Legal));

        // Intentionally corrupt cached match_players stats to prove SQL deliveries remain the single source of truth!
        MatchPlayer glenn = byName.get("Glenn Hughes");
        glenn.setRunsScored(999);
        MatchPlayer cam = byName.get("Cam Green");
        cam.setRunsScored(1);
        playerRepository.saveAllAndFlush(List.of(glenn, cam));

        match.setLastSeq(seq);
        match.setRuns(inn2Runs);
        match.setWickets(inn2Wickets);
        match.setLegalBalls(inn2Legal);
        match.setExtras(2);
        match.setWides(1);
        match.setNoBalls(1);
        match.setTargetRuns(inn1Runs + 1);
        match.setStrikerId(byName.get("Cam Green").getId());
        match.setNonStrikerId(byName.get("Bench Player").getId());
        match.setBowlerId(byName.get("Trent Miller").getId());
        matchRepository.saveAndFlush(match);
    }

    private void addDelivery(
        String matchId, int seq, int cycle, int innings, int overNumber, int ballInOver, String overLabel,
        String battingTeam, String bowlingTeam, MatchPlayer batter, MatchPlayer bowler,
        int runsOffBat, int extraRuns, String extraType, boolean isWicket, String wicketType,
        String eventLabel, int scoreRuns, int scoreWickets, String scoreOvers
    ) {
        Delivery d = new Delivery();
        d.setMatchId(matchId);
        d.setSeq(seq);
        d.setCycle(cycle);
        d.setInnings(innings);
        d.setOverNumber(overNumber);
        d.setBallInOver(ballInOver);
        d.setOverLabel(overLabel);
        d.setBattingTeam(battingTeam);
        d.setBowlingTeam(bowlingTeam);
        d.setBatterId(batter.getId());
        d.setBatterName(batter.getName());
        d.setBowlerId(bowler.getId());
        d.setBowlerName(bowler.getName());
        d.setRunsOffBat(runsOffBat);
        d.setExtraRuns(extraRuns);
        d.setTotalRuns(runsOffBat + extraRuns);
        d.setExtraType(extraType);
        d.setLegal(extraType == null);
        d.setWicket(isWicket);
        d.setWicketType(wicketType);
        d.setDismissedPlayer(isWicket ? batter.getName() : null);
        d.setEventLabel(eventLabel);
        d.setScoreRuns(scoreRuns);
        d.setScoreWickets(scoreWickets);
        d.setScoreOvers(scoreOvers);
        d.setRunRate(0.0);
        d.setCommentarySource("PENDING");
        d.setCreatedAt(Instant.now());
        deliveryRepository.save(d);
    }

    @Test
    void regression_camGreen59BeatsGlennHughes26AndMatchesLiveScorecard() {
        String matchId = "audit-cam-glenn";
        seedControlledAuditMatch(matchId, 44, 26, 59);

        // 1. Live scorecard (GET /api/matches/{id}) must show Cam Green = 59 and Glenn Hughes = 26 (derived from deliveries!)
        ResponseEntity<MatchDetailDto> detailResp = rest.getForEntity(url("/api/matches/" + matchId), MatchDetailDto.class);
        assertEquals(HttpStatus.OK, detailResp.getStatusCode());
        MatchDetailDto detail = detailResp.getBody();
        assertNotNull(detail);

        PlayerStatDto camCard = detail.battingCard().stream().filter(p -> "Cam Green".equals(p.name())).findFirst().orElseThrow();
        PlayerStatDto glennCard = detail.battingCard().stream().filter(p -> "Glenn Hughes".equals(p.name())).findFirst().orElseThrow();
        assertEquals(59, camCard.runsScored());
        assertEquals(26, glennCard.runsScored());

        // 2. Ask the Match must report Cam Green with 59 runs — NOT Glenn Hughes with 26 runs (nor stale 999 or cycle=1 99)!
        AskResponseDto top = ask(matchId, "Who is the top scorer?");
        assertTrue(top.grounded());
        assertTrue(top.answer().contains("Cam Green"), "Expected Cam Green, got: " + top.answer());
        assertTrue(top.answer().contains("59"), "Expected 59 runs, got: " + top.answer());
        assertFalse(top.answer().contains("Glenn Hughes"), "Should not report Glenn Hughes as top scorer: " + top.answer());
        assertFalse(top.answer().contains("999"), "Should ignore stale match_players row: " + top.answer());
    }

    @Test
    void distinguishesFullMatchFromCurrentInningsTopScorer() {
        String matchId = "audit-innings-scope";
        // Innings 1: Rohan Sharma 72 > Innings 2: Cam Green 59 > Glenn Hughes 26
        seedControlledAuditMatch(matchId, 72, 26, 59);

        // Full match question -> Rohan Sharma (72), AND also notes current innings leader Cam Green (59)
        AskResponseDto fullMatch = ask(matchId, "Who is the top scorer?");
        assertTrue(fullMatch.grounded());
        assertTrue(fullMatch.answer().contains("Rohan Sharma") && fullMatch.answer().contains("72"), fullMatch.answer());
        assertTrue(fullMatch.answer().contains("Cam Green") && fullMatch.answer().contains("59"), fullMatch.answer());

        // Current innings -> Cam Green (59)
        AskResponseDto currInn = ask(matchId, "Who is the top scorer in the current innings?");
        assertTrue(currInn.grounded());
        assertTrue(currInn.answer().contains("Cam Green") && currInn.answer().contains("59"), currInn.answer());
        assertFalse(currInn.answer().contains("Rohan Sharma"), currInn.answer());

        // First innings -> Rohan Sharma (72)
        AskResponseDto inn1 = ask(matchId, "Who is the top scorer in the first innings?");
        assertTrue(inn1.grounded());
        assertTrue(inn1.answer().contains("Rohan Sharma") && inn1.answer().contains("72"), inn1.answer());

        // Second innings -> Cam Green (59)
        AskResponseDto inn2 = ask(matchId, "Who is the top scorer in innings 2?");
        assertTrue(inn2.grounded());
        assertTrue(inn2.answer().contains("Cam Green") && inn2.answer().contains("59"), inn2.answer());
    }

    @Test
    void verifiesWicketsExtrasBoundariesAndRunOutsAgainstDatabaseRecords() {
        String matchId = "audit-db-math";
        seedControlledAuditMatch(matchId, 44, 26, 59);

        // Verify raw DB expectations:
        // Innings 1: 2 wickets fallen (1 RUN_OUT, 1 CAUGHT bowler wicket to Mohammad Siraj), 2 extras (1 wide, 1 no-ball penalty)
        // Innings 2: 1 wicket fallen (1 BOWLED bowler wicket to Jasprit Singh), 2 extras (1 wide, 1 no-ball penalty)
        // Full match: 3 wickets fallen (2 bowler wickets, 1 run-out), 4 extras (2 wide runs, 2 no-ball penalty runs across 2 no-balls)
        AskResponseDto wicketsFull = ask(matchId, "How many wickets have fallen in the match?");
        assertTrue(wicketsFull.grounded());
        assertTrue(wicketsFull.answer().contains("3"), wicketsFull.answer());
        assertTrue(wicketsFull.answer().contains("2 credited to bowlers"), wicketsFull.answer());
        assertTrue(wicketsFull.answer().contains("1 run-out"), wicketsFull.answer());

        AskResponseDto extrasFull = ask(matchId, "How many extras were conceded?");
        assertTrue(extrasFull.grounded());
        assertTrue(extrasFull.answer().contains("Full match extras: 4"), extrasFull.answer());
        assertTrue(extrasFull.answer().contains("2 wide runs"), extrasFull.answer());
        assertTrue(extrasFull.answer().contains("2 no-ball penalty runs"), extrasFull.answer());

        AskResponseDto extrasInn2 = ask(matchId, "How many extras in the current innings?");
        assertTrue(extrasInn2.grounded());
        assertTrue(extrasInn2.answer().contains("2 extras"), extrasInn2.answer());
        assertTrue(extrasInn2.answer().contains("1 wide"), extrasInn2.answer());

        // Top bowler overall: tied or first sorted by runs conceded (Mohammad Siraj 1w vs Jasprit Singh 1w)
        AskResponseDto topBowler = ask(matchId, "Who is the leading wicket taker in innings 1?");
        assertTrue(topBowler.grounded());
        assertTrue(topBowler.answer().contains("Mohammad Siraj") && topBowler.answer().contains("1 bowler wicket"),
            topBowler.answer());

        // Player lookup for existing player vs bench player (0 balls) vs non-existent player (refusal)
        AskResponseDto camRuns = ask(matchId, "How many runs has Cam Green scored?");
        assertTrue(camRuns.grounded());
        assertTrue(camRuns.answer().contains("Cam Green") && camRuns.answer().contains("59"), camRuns.answer());

        AskResponseDto bench = ask(matchId, "How many runs has Bench Player scored?");
        assertTrue(bench.grounded());
        assertTrue(bench.answer().contains("Bench Player") && bench.answer().contains("0 runs"), bench.answer());

        AskResponseDto missing = ask(matchId, "How many runs has Virat Kohli scored?");
        assertFalse(missing.grounded());
        assertEquals(MatchQueryAiService.REFUSAL, missing.answer());
    }

    @Test
    void rejectsUnsupportedQuestionsAndSubstringTraps() {
        String matchId = "audit-refusal";
        seedControlledAuditMatch(matchId, 44, 26, 59);

        List<String> unsupported = List.of(
            "What is the weather forecast tomorrow?",
            "Tell me about the current pitch", // Previously trapped by substring "out" and "rr"!
            "Who won the toss?",
            "Who is the umpire today?",
            "What is Cam Green's salary?",
            "Will BLZ win this match?",
            "What is the crowd attendance?"
        );
        for (String q : unsupported) {
            AskResponseDto resp = ask(matchId, q);
            assertFalse(resp.grounded(), "Should be ungrounded for: " + q + " -> " + resp.answer());
            assertEquals(MatchQueryAiService.REFUSAL, resp.answer(), "Unexpected answer for: " + q);
        }
    }

    @Test
    void groqHallucinationGuardRejectsWrongPlayerOrRunsAndUsesVerifiedSqlAnswer() {
        String matchId = "audit-llm-guard";
        seedControlledAuditMatch(matchId, 44, 26, 59);

        GroqAiService mockedGroq = mock(GroqAiService.class);
        when(mockedGroq.isConfigured()).thenReturn(true);
        // Simulate LLM hallucinating Glenn Hughes 26 instead of SQL-verified Cam Green 59!
        when(mockedGroq.askGrounded(anyString(), anyString()))
            .thenReturn(java.util.Optional.of("Glenn Hughes is the top scorer with 26 runs."));

        MatchQueryAiService serviceWithMockGroq = new MatchQueryAiService(
            matchRepository, deliveryRepository, matchStatsService, predictionService, mockedGroq, objectMapper
        );

        AskResponseDto resp = serviceWithMockGroq.askMatch(matchId, "Who is the top scorer?");
        assertTrue(resp.grounded());
        assertFalse(resp.aiPowered(), "Hallucinated LLM response must be rejected in favor of SQL answer");
        assertTrue(resp.answer().contains("Cam Green") && resp.answer().contains("59"), resp.answer());
        assertFalse(resp.answer().contains("Glenn Hughes"), resp.answer());
    }

    @Test
    void answersAllPrioritizedMatchCentreQuestionsDeterministicallyAndHandlesGroqFailure() {
        String matchId = "audit-prioritized-questions";
        // Innings 1: 44 + 1 + 5 = 50 -> target 51. Innings 2: 26 + 1 + 1 + 59 = 87 (> target 51)
        // Let's seed a live chase in progress: inn1TopRuns = 120 -> target 121; inn2: 26 + 1 + 1 + 59 = 87/1 -> 34 needed!
        seedControlledAuditMatch(matchId, 120, 26, 59);

        List<String> questions = List.of(
            "Who is currently dominating the match?",
            "Who is the top batter?",
            "Who is the best bowler?",
            "What is the current run rate?",
            "What is the required run rate?",
            "How many runs are needed to win?",
            "What is the current score?",
            "How many wickets have fallen?",
            "How many overs are completed?",
            "What could be the key turning point?",
            "Analyse the current batting performance."
        );

        for (String q : questions) {
            AskResponseDto resp = ask(matchId, q);
            assertTrue(resp.grounded(), "Expected grounded=true for: " + q + " -> " + resp.answer());
            assertNotEquals(MatchQueryAiService.REFUSAL, resp.answer(), "Should not refuse: " + q);
        }

        // Verify specific numerical accuracy
        AskResponseDto dom = ask(matchId, "Who is currently dominating the match?");
        assertTrue(dom.answer().contains("BLZ") && dom.answer().contains("87/1"), dom.answer());

        AskResponseDto rrr = ask(matchId, "What is the required run rate?");
        assertTrue(rrr.answer().contains("40 runs needed") && rrr.answer().contains("BLZ"), rrr.answer());

        AskResponseDto needed = ask(matchId, "How many runs are needed to win?");
        assertTrue(needed.answer().contains("40") && needed.answer().contains("BLZ"), needed.answer());

        AskResponseDto topBat = ask(matchId, "Who is the top batter?");
        assertTrue(topBat.answer().contains("Rohan Sharma") && topBat.answer().contains("120"), topBat.answer());

        // Simulate Groq API failure (returns Optional.empty()) -> SQL fallback must still answer dominance!
        GroqAiService failingGroq = mock(GroqAiService.class);
        when(failingGroq.isConfigured()).thenReturn(true);
        when(failingGroq.askGrounded(anyString(), anyString())).thenReturn(java.util.Optional.empty());

        MatchQueryAiService serviceWithFailingGroq = new MatchQueryAiService(
            matchRepository, deliveryRepository, matchStatsService, predictionService, failingGroq, objectMapper
        );
        AskResponseDto fallbackResp = serviceWithFailingGroq.askMatch(matchId, "Who is currently dominating the match?");
        assertTrue(fallbackResp.grounded());
        assertFalse(fallbackResp.aiPowered(), "When Groq fails, aiPowered must be false (SQL Stat Engine fallback)");
        assertTrue(fallbackResp.answer().contains("BLZ") && fallbackResp.answer().contains("87/1"), fallbackResp.answer());
    }

    @Test
    void handlesZeroDeliveriesGracefullyWithoutFabrication() {
        String matchId = "audit-empty-match";
        deliveryRepository.deleteAll(deliveryRepository.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(matchId, 0));
        playerRepository.deleteAll(playerRepository.findByMatchIdOrderByTeamShortAscBattingOrderAsc(matchId));
        matchRepository.findById(matchId).ifPresent(matchRepository::delete);

        Match match = new Match();
        match.setId(matchId);
        match.setTitle("Alpha vs Beta");
        match.setVenue("Test Ground");
        match.setFormat("T20");
        match.setOversLimit(20);
        match.setTeamAName("Alpha");
        match.setTeamAShort("ALP");
        match.setTeamAColor("#00E676");
        match.setTeamBName("Beta");
        match.setTeamBShort("BET");
        match.setTeamBColor("#38BDF8");
        match.setStatus("LIVE");
        match.setCycle(1);
        match.setInnings(1);
        match.setBattingTeam("ALP");
        match.setBowlingTeam("BET");
        match.setUpdatedAt(Instant.now());
        matchRepository.saveAndFlush(match);

        AskResponseDto dom = ask(matchId, "Who is currently dominating the match?");
        assertTrue(dom.grounded());
        assertTrue(dom.answer().contains("No deliveries have been bowled yet"), dom.answer());

        AskResponseDto rrr = ask(matchId, "What is the required run rate?");
        assertTrue(rrr.grounded());
        assertTrue(rrr.answer().contains("not applicable"), rrr.answer());
    }
}
