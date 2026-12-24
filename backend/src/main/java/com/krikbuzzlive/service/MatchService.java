package com.krikbuzzlive.service;

import com.krikbuzzlive.dto.*;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

@Service
public class MatchService {

    private static final int MAX_BALLS_PAGE = 200;

    private final MatchRepository matchRepository;
    private final MatchPlayerRepository playerRepository;
    private final DeliveryRepository deliveryRepository;
    private final MatchStatsService matchStatsService;

    public MatchService(
        MatchRepository matchRepository,
        MatchPlayerRepository playerRepository,
        DeliveryRepository deliveryRepository,
        MatchStatsService matchStatsService
    ) {
        this.matchRepository = matchRepository;
        this.playerRepository = playerRepository;
        this.deliveryRepository = deliveryRepository;
        this.matchStatsService = matchStatsService;
    }

    @Transactional(readOnly = true)
    public List<MatchSummaryDto> listMatches() {
        return matchRepository.findAll().stream()
            .map(MatchSummaryDto::from)
            .toList();
    }

    @Transactional(readOnly = true)
    public MatchDetailDto getMatchDetail(String matchId) {
        Match match = matchRepository.findById(matchId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "Match not found: " + matchId));

        List<MatchPlayer> allPlayers = playerRepository.findByMatchIdOrderByTeamShortAscBattingOrderAsc(matchId);
        // Derive scorecard stats directly from the deliveries table so scoreboard and Ask the Match always agree.
        MatchStatsService.MatchStatsSnapshot stats = matchStatsService.compute(match);

        List<PlayerStatDto> battingCard = allPlayers.stream()
            .filter(p -> p.getTeamShort().equals(match.getBattingTeam()))
            .map(p -> toPlayerStatDto(p, stats.currentBatterById().get(p.getId()), stats.currentBowlerById().get(p.getId())))
            .toList();

        List<PlayerStatDto> bowlingCard = allPlayers.stream()
            .filter(p -> p.getTeamShort().equals(match.getBowlingTeam()))
            .filter(p -> stats.currentBowlerById().containsKey(p.getId()) || Objects.equals(p.getId(), match.getBowlerId()))
            .map(p -> toPlayerStatDto(p, stats.currentBatterById().get(p.getId()), stats.currentBowlerById().get(p.getId())))
            .toList();

        PlayerStatDto striker = findPlayerStat(allPlayers, match.getStrikerId(), stats);
        PlayerStatDto nonStriker = findPlayerStat(allPlayers, match.getNonStrikerId(), stats);
        PlayerStatDto currentBowler = findPlayerStat(allPlayers, match.getBowlerId(), stats);

        int currentOver = match.getCurrentOverNumber();
        List<DeliveryDto> currentOverBalls = deliveryRepository
            .findByMatchIdAndCycleAndInningsAndOverNumberOrderBySeqAsc(
                matchId, match.getCycle(), match.getInnings(), currentOver)
            .stream()
            .map(DeliveryDto::from)
            .toList();

        List<DeliveryDto> recentBalls = deliveryRepository
            .findByMatchIdOrderBySeqDesc(matchId, PageRequest.of(0, 30))
            .stream()
            .map(DeliveryDto::from)
            .toList();

        MatchStatsService.InningsSummary inn = stats.currentInningsSummary();
        MatchSummaryDto summary = new MatchSummaryDto(
            match.getId(), match.getTitle(), match.getVenue(), match.getFormat(), match.getOversLimit(),
            match.getTeamAName(), match.getTeamAShort(), match.getTeamAColor(),
            match.getTeamBName(), match.getTeamBShort(), match.getTeamBColor(),
            match.getStatus(), match.getCycle(), match.getInnings(), match.getBattingTeam(), match.getBowlingTeam(),
            inn.totalRuns(), inn.wicketsFallen(), inn.legalBalls(), inn.overs(), inn.runRate(),
            inn.extras(), inn.wideRuns(), inn.noBallCount(), match.getTargetRuns(), match.getFirstInningsSummary(),
            match.getLastSeq(), match.getCurrentOverNumber(), match.getNextPredictableOver(),
            match.getPartnershipRuns(), match.getPartnershipBalls(), match.getResultText(), match.getUpdatedAt()
        );

        return new MatchDetailDto(
            summary,
            striker,
            nonStriker,
            currentBowler,
            battingCard,
            bowlingCard,
            currentOverBalls,
            recentBalls
        );
    }

    @Transactional(readOnly = true)
    public BallsResponseDto getBallsSince(String matchId, int since) {
        Match match = matchRepository.findById(matchId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "Match not found: " + matchId));

        int safeSince = Math.max(0, since);
        // Fetch newest-first bounded page so since=0 on a long-running match never loads
        // the entire history into heap, then return in ascending seq order.
        List<DeliveryDto> balls = new ArrayList<>(
            deliveryRepository.findByMatchIdAndSeqGreaterThanOrderBySeqDesc(
                matchId, safeSince, PageRequest.of(0, MAX_BALLS_PAGE))
            .stream()
            .map(DeliveryDto::from)
            .toList()
        );
        Collections.reverse(balls);

        return new BallsResponseDto(matchId, safeSince, match.getLastSeq(), balls, MatchSummaryDto.from(match));
    }

    private PlayerStatDto findPlayerStat(List<MatchPlayer> players, Long id, MatchStatsService.MatchStatsSnapshot stats) {
        if (id == null) return null;
        return players.stream()
            .filter(p -> Objects.equals(p.getId(), id))
            .findFirst()
            .map(p -> toPlayerStatDto(p, stats.currentBatterById().get(p.getId()), stats.currentBowlerById().get(p.getId())))
            .orElse(null);
    }

    private PlayerStatDto toPlayerStatDto(
        MatchPlayer p,
        MatchStatsService.BatterAgg bat,
        MatchStatsService.BowlerAgg bowl
    ) {
        int runs = bat != null ? bat.runs() : 0;
        int balls = bat != null ? bat.balls() : 0;
        int fours = bat != null ? bat.fours() : 0;
        int sixes = bat != null ? bat.sixes() : 0;
        boolean isOut = bat != null && bat.out();
        String dismissal = bat != null ? bat.dismissalText() : null;
        double sr = MatchStatsService.computeStrikeRate(runs, balls);

        int ballsBowled = bowl != null ? bowl.legalBalls() : 0;
        int runsConceded = bowl != null ? bowl.runsConceded() : 0;
        int wicketsTaken = bowl != null ? bowl.wicketsTaken() : 0;
        String oversBowled = MatchStatsService.formatOvers(ballsBowled);
        double economy = MatchStatsService.computeEconomy(runsConceded, ballsBowled);

        return new PlayerStatDto(
            p.getId(), p.getTeamShort(), p.getName(), p.getPlayerRole(), p.getBattingOrder(),
            runs, balls, fours, sixes, sr, isOut, dismissal,
            ballsBowled, oversBowled, runsConceded, wicketsTaken, economy
        );
    }
}
