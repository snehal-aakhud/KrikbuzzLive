package com.krikbuzzlive.service;

import com.krikbuzzlive.dto.DeliveryDto;
import com.krikbuzzlive.dto.LeaderboardEntryDto;
import com.krikbuzzlive.dto.MatchSummaryDto;
import com.krikbuzzlive.entity.Delivery;
import com.krikbuzzlive.entity.Match;
import com.krikbuzzlive.entity.MatchPlayer;
import com.krikbuzzlive.exception.ApiException;
import com.krikbuzzlive.repository.DeliveryRepository;
import com.krikbuzzlive.repository.MatchPlayerRepository;
import com.krikbuzzlive.repository.MatchRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;

@Service
public class MatchSimulationService {

    private static final Logger log = LoggerFactory.getLogger(MatchSimulationService.class);
    private static final String[] WICKET_TYPES = {"CAUGHT", "BOWLED", "LBW", "RUN_OUT"};

    private final MatchRepository matchRepository;
    private final MatchPlayerRepository playerRepository;
    private final DeliveryRepository deliveryRepository;
    private final PredictionService predictionService;
    private final MatchWebSocketBroadcaster broadcaster;
    private final GroqAiService groqAiService;
    private final SecureRandom random = new SecureRandom();

    public MatchSimulationService(
        MatchRepository matchRepository,
        MatchPlayerRepository playerRepository,
        DeliveryRepository deliveryRepository,
        PredictionService predictionService,
        MatchWebSocketBroadcaster broadcaster,
        GroqAiService groqAiService
    ) {
        this.matchRepository = matchRepository;
        this.playerRepository = playerRepository;
        this.deliveryRepository = deliveryRepository;
        this.predictionService = predictionService;
        this.broadcaster = broadcaster;
        this.groqAiService = groqAiService;
    }

    @Transactional
    public SimulatedBallResult recordNextBall(String matchId) {
        Match match = matchRepository.findByIdForUpdate(matchId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "Match not found: " + matchId));

        // If previous innings/match just ended, seamlessly start next innings or fresh demo cycle.
        prepareMatchIfTransitionNeeded(match);

        List<MatchPlayer> battingSquad = playerRepository
            .findByMatchIdAndTeamShortOrderByBattingOrderAsc(matchId, match.getBattingTeam());
        List<MatchPlayer> bowlingSquad = playerRepository
            .findByMatchIdAndTeamShortOrderByBattingOrderAsc(matchId, match.getBowlingTeam());

        MatchPlayer striker = resolvePlayer(battingSquad, match.getStrikerId(), 0);
        MatchPlayer nonStriker = resolvePlayer(battingSquad, match.getNonStrikerId(), 1);
        MatchPlayer bowler = resolvePlayer(bowlingSquad, match.getBowlerId(), bowlingSquad.size() - 1);

        int deliveryCycle = match.getCycle();
        int deliveryInnings = match.getInnings();
        int overNumber = (match.getLegalBalls() / 6) + 1;
        int priorLegalInOver = match.getLegalBalls() % 6;

        BallOutcome outcome = generateOutcome();

        int nextSeq = match.getLastSeq() + 1;
        int totalRuns = outcome.runsOffBat + outcome.extraRuns;
        boolean legal = outcome.extraType == null;

        match.setLastSeq(nextSeq);
        match.setRuns(match.getRuns() + totalRuns);
        match.setExtras(match.getExtras() + outcome.extraRuns);
        if ("WIDE".equals(outcome.extraType)) {
            match.setWides(match.getWides() + outcome.extraRuns);
        } else if ("NO_BALL".equals(outcome.extraType)) {
            match.setNoBalls(match.getNoBalls() + 1);
        }

        if (legal) {
            match.setLegalBalls(match.getLegalBalls() + 1);
            match.setPartnershipBalls(match.getPartnershipBalls() + 1);
            striker.setBallsFaced(striker.getBallsFaced() + 1);
            bowler.setBallsBowled(bowler.getBallsBowled() + 1);
        } else if ("NO_BALL".equals(outcome.extraType)) {
            // In cricket, runs off bat on a no-ball still credit batter & balls faced.
            striker.setBallsFaced(striker.getBallsFaced() + 1);
        }

        if (outcome.runsOffBat > 0) {
            striker.setRunsScored(striker.getRunsScored() + outcome.runsOffBat);
            if (outcome.runsOffBat == 4) striker.setFours(striker.getFours() + 1);
            if (outcome.runsOffBat == 6) striker.setSixes(striker.getSixes() + 1);
        }
        bowler.setRunsConceded(bowler.getRunsConceded() + totalRuns);
        match.setPartnershipRuns(match.getPartnershipRuns() + totalRuns);

        String dismissedName = null;
        if (outcome.wicket) {
            match.setWickets(match.getWickets() + 1);
            striker.setOut(true);
            dismissedName = striker.getName();
            striker.setDismissalText(outcome.wicketType + " b " + bowler.getName());
            if (!"RUN_OUT".equals(outcome.wicketType)) {
                bowler.setWicketsTaken(bowler.getWicketsTaken() + 1);
            }
            match.setPartnershipRuns(0);
            match.setPartnershipBalls(0);
        }

        int ballInOverDisplay = legal ? priorLegalInOver + 1 : priorLegalInOver;
        String overLabel = (overNumber - 1) + "." + (legal ? ballInOverDisplay : priorLegalInOver);
        String scoreOvers = match.getOversFormatted();
        double runRate = match.getRunRate();

        Delivery delivery = new Delivery();
        delivery.setMatchId(matchId);
        delivery.setSeq(nextSeq);
        delivery.setCycle(deliveryCycle);
        delivery.setInnings(deliveryInnings);
        delivery.setOverNumber(overNumber);
        delivery.setBallInOver(legal ? ballInOverDisplay : priorLegalInOver);
        delivery.setOverLabel(overLabel);
        delivery.setBattingTeam(match.getBattingTeam());
        delivery.setBowlingTeam(match.getBowlingTeam());
        delivery.setBatterId(striker.getId());
        delivery.setBatterName(striker.getName());
        delivery.setBowlerId(bowler.getId());
        delivery.setBowlerName(bowler.getName());
        delivery.setRunsOffBat(outcome.runsOffBat);
        delivery.setExtraRuns(outcome.extraRuns);
        delivery.setTotalRuns(totalRuns);
        delivery.setExtraType(outcome.extraType);
        delivery.setLegal(legal);
        delivery.setWicket(outcome.wicket);
        delivery.setWicketType(outcome.wicketType);
        delivery.setDismissedPlayer(dismissedName);
        delivery.setEventLabel(outcome.eventLabel);
        delivery.setScoreRuns(match.getRuns());
        delivery.setScoreWickets(match.getWickets());
        delivery.setScoreOvers(scoreOvers);
        delivery.setRunRate(runRate);
        delivery.setCommentary(null);
        delivery.setCommentarySource("PENDING");
        delivery.setCreatedAt(Instant.now());

        // Bring in next batter on wicket if innings continues
        if (outcome.wicket && match.getWickets() < 10) {
            int nextIdx = match.getNextBatterIndex() - 1;
            if (nextIdx >= 0 && nextIdx < battingSquad.size()) {
                MatchPlayer incoming = battingSquad.get(nextIdx);
                match.setStrikerId(incoming.getId());
                match.setNextBatterIndex(match.getNextBatterIndex() + 1);
            }
        } else {
            // Rotate strike on odd runs off the bat
            if (outcome.runsOffBat % 2 == 1) {
                Long tmp = match.getStrikerId();
                match.setStrikerId(match.getNonStrikerId());
                match.setNonStrikerId(tmp);
            }
        }

        // Handle completed over (6th legal ball)
        boolean overCompleted = legal && (match.getLegalBalls() % 6 == 0);
        if (overCompleted) {
            // Rotate strike at end of over
            Long tmp = match.getStrikerId();
            match.setStrikerId(match.getNonStrikerId());
            match.setNonStrikerId(tmp);

            // Switch bowler from bowling squad (last 5 players rotate)
            MatchPlayer nextBowler = pickNextBowler(bowlingSquad, match.getBowlerId());
            match.setBowlerId(nextBowler.getId());
        }

        // Update innings status / chase result text
        updateMatchStatusAfterBall(match);
        match.setUpdatedAt(Instant.now());

        playerRepository.saveAll(List.of(striker, nonStriker, bowler));
        Delivery savedDelivery = deliveryRepository.saveAndFlush(delivery);
        Match savedMatch = matchRepository.saveAndFlush(match);

        DeliveryDto deliveryDto = DeliveryDto.from(savedDelivery);
        MatchSummaryDto matchDto = MatchSummaryDto.from(savedMatch);

        // Score completed over strictly once within DB transaction / post-commit notice
        Optional<PredictionService.ScoringResult> scoringResult = overCompleted
            ? predictionService.scoreCompletedOver(matchId, deliveryCycle, deliveryInnings, overNumber)
            : Optional.empty();

        List<LeaderboardEntryDto> updatedLeaderboard = scoringResult.isPresent()
            ? predictionService.getLeaderboard(matchId)
            : List.of();

        // CRITICAL: Broadcast & AI commentary run ONLY AFTER PostgreSQL commits this delivery.
        Runnable postCommitWork = () -> {
            broadcaster.broadcastBall(deliveryDto, matchDto);
            scoringResult.ifPresent(sr -> broadcaster.broadcastLeaderboard(
                matchId, updatedLeaderboard, sr.overNumber(), sr.actualRuns(), sr.actualBucket()));
            groqAiService.generateAndPersistCommentaryAsync(matchId, deliveryDto.seq());
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    postCommitWork.run();
                }
            });
        } else {
            postCommitWork.run();
        }

        return new SimulatedBallResult(deliveryDto, matchDto);
    }

    private void prepareMatchIfTransitionNeeded(Match match) {
        if ("INNINGS_BREAK".equals(match.getStatus())) {
            String prevBat = match.getBattingTeam();
            String prevBowl = match.getBowlingTeam();
            match.setInnings(2);
            match.setBattingTeam(prevBowl);
            match.setBowlingTeam(prevBat);
            match.setTargetRuns(match.getRuns() + 1);
            match.setRuns(0);
            match.setWickets(0);
            match.setLegalBalls(0);
            match.setExtras(0);
            match.setWides(0);
            match.setNoBalls(0);
            match.setPartnershipRuns(0);
            match.setPartnershipBalls(0);
            match.setNextBatterIndex(3);
            match.setStatus("LIVE");
            match.setResultText("Chasing " + match.getTargetRuns() + " runs to win");
            resetTeamLineup(match);
        } else if ("COMPLETED".equals(match.getStatus())) {
            // Keep demo match always live while incrementing cycle & preserving monotonic seq!
            match.setCycle(match.getCycle() + 1);
            match.setInnings(1);
            match.setBattingTeam(match.getTeamAShort());
            match.setBowlingTeam(match.getTeamBShort());
            match.setTargetRuns(null);
            match.setFirstInningsSummary(null);
            match.setRuns(0);
            match.setWickets(0);
            match.setLegalBalls(0);
            match.setExtras(0);
            match.setWides(0);
            match.setNoBalls(0);
            match.setPartnershipRuns(0);
            match.setPartnershipBalls(0);
            match.setNextBatterIndex(3);
            match.setStatus("LIVE");
            match.setResultText("New match underway (Cycle #" + match.getCycle() + ")");
            List<MatchPlayer> all = playerRepository.findByMatchIdOrderByTeamShortAscBattingOrderAsc(match.getId());
            all.forEach(MatchPlayer::resetStats);
            playerRepository.saveAll(all);
            resetTeamLineup(match);
        }
    }

    private void resetTeamLineup(Match match) {
        List<MatchPlayer> batters = playerRepository
            .findByMatchIdAndTeamShortOrderByBattingOrderAsc(match.getId(), match.getBattingTeam());
        List<MatchPlayer> bowlers = playerRepository
            .findByMatchIdAndTeamShortOrderByBattingOrderAsc(match.getId(), match.getBowlingTeam());
        if (batters.size() >= 2) {
            match.setStrikerId(batters.get(0).getId());
            match.setNonStrikerId(batters.get(1).getId());
        }
        if (!bowlers.isEmpty()) {
            match.setBowlerId(bowlers.get(bowlers.size() - 1).getId());
        }
    }

    private void updateMatchStatusAfterBall(Match match) {
        int maxBalls = match.getOversLimit() * 6;
        boolean inningsEnded = match.getLegalBalls() >= maxBalls || match.getWickets() >= 10;

        if (match.getInnings() == 1) {
            if (inningsEnded) {
                match.setFirstInningsSummary(String.format("%s %d/%d (%s)",
                    match.getBattingTeam(), match.getRuns(), match.getWickets(), match.getOversFormatted()));
                match.setStatus("INNINGS_BREAK");
                match.setResultText("Innings break: " + match.getBowlingTeam() + " need " + (match.getRuns() + 1) + " runs");
            } else {
                match.setStatus("LIVE");
                match.setResultText(match.getBattingTeam() + " batting • Innings 1");
            }
        } else {
            int target = match.getTargetRuns() != null ? match.getTargetRuns() : 0;
            if (match.getRuns() >= target) {
                match.setStatus("COMPLETED");
                match.setResultText(match.getBattingTeam() + " won by " + (10 - match.getWickets()) + " wickets");
            } else if (inningsEnded) {
                match.setStatus("COMPLETED");
                int margin = target - 1 - match.getRuns();
                if (margin == 0) {
                    match.setResultText("Match tied!");
                } else {
                    match.setResultText(match.getBowlingTeam() + " won by " + margin + " runs");
                }
            } else {
                int needed = target - match.getRuns();
                int ballsLeft = Math.max(0, maxBalls - match.getLegalBalls());
                match.setStatus("LIVE");
                match.setResultText(match.getBattingTeam() + " need " + needed + " off " + ballsLeft + " balls");
            }
        }
    }

    private MatchPlayer resolvePlayer(List<MatchPlayer> squad, Long id, int fallbackIdx) {
        if (id != null) {
            for (MatchPlayer p : squad) {
                if (Objects.equals(p.getId(), id)) {
                    return p;
                }
            }
        }
        return squad.get(Math.max(0, Math.min(fallbackIdx, squad.size() - 1)));
    }

    private MatchPlayer pickNextBowler(List<MatchPlayer> bowlingSquad, Long currentBowlerId) {
        int start = Math.max(0, bowlingSquad.size() - 5);
        List<MatchPlayer> candidates = bowlingSquad.subList(start, bowlingSquad.size());
        for (int i = 0; i < candidates.size(); i++) {
            if (Objects.equals(candidates.get(i).getId(), currentBowlerId)) {
                return candidates.get((i + 1) % candidates.size());
            }
        }
        return candidates.get(0);
    }

    private BallOutcome generateOutcome() {
        int roll = random.nextInt(100);
        if (roll < 26) return new BallOutcome(0, 0, null, false, null, "0");
        if (roll < 55) return new BallOutcome(1, 0, null, false, null, "1");
        if (roll < 67) return new BallOutcome(2, 0, null, false, null, "2");
        if (roll < 70) return new BallOutcome(3, 0, null, false, null, "3");
        if (roll < 82) return new BallOutcome(4, 0, null, false, null, "4");
        if (roll < 88) return new BallOutcome(6, 0, null, false, null, "6");
        if (roll < 93) {
            String wType = WICKET_TYPES[random.nextInt(WICKET_TYPES.length)];
            return new BallOutcome(0, 0, null, true, wType, "W");
        }
        if (roll < 97) return new BallOutcome(0, 1, "WIDE", false, null, "WD");
        // No-ball (1 extra + occasional runs off bat)
        int batRuns = random.nextInt(10) < 4 ? (random.nextBoolean() ? 1 : 4) : 0;
        return new BallOutcome(batRuns, 1, "NO_BALL", false, null, "NB");
    }

    private record BallOutcome(int runsOffBat, int extraRuns, String extraType, boolean wicket, String wicketType, String eventLabel) {}

    public record SimulatedBallResult(DeliveryDto ball, MatchSummaryDto match) {}
}
