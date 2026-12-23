package com.krikbuzzlive.service;

import com.krikbuzzlive.dto.*;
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

import java.util.List;
import java.util.Objects;

@Service
public class MatchService {

    private final MatchRepository matchRepository;
    private final MatchPlayerRepository playerRepository;
    private final DeliveryRepository deliveryRepository;

    public MatchService(
        MatchRepository matchRepository,
        MatchPlayerRepository playerRepository,
        DeliveryRepository deliveryRepository
    ) {
        this.matchRepository = matchRepository;
        this.playerRepository = playerRepository;
        this.deliveryRepository = deliveryRepository;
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

        PlayerStatDto striker = findPlayer(allPlayers, match.getStrikerId());
        PlayerStatDto nonStriker = findPlayer(allPlayers, match.getNonStrikerId());
        PlayerStatDto currentBowler = findPlayer(allPlayers, match.getBowlerId());

        List<PlayerStatDto> battingCard = allPlayers.stream()
            .filter(p -> p.getTeamShort().equals(match.getBattingTeam()))
            .map(PlayerStatDto::from)
            .toList();

        List<PlayerStatDto> bowlingCard = allPlayers.stream()
            .filter(p -> p.getTeamShort().equals(match.getBowlingTeam()))
            .filter(p -> p.getBallsBowled() > 0 || Objects.equals(p.getId(), match.getBowlerId()))
            .map(PlayerStatDto::from)
            .toList();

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

        return new MatchDetailDto(
            MatchSummaryDto.from(match),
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
        List<DeliveryDto> balls = deliveryRepository.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(matchId, safeSince)
            .stream()
            .map(DeliveryDto::from)
            .toList();

        return new BallsResponseDto(matchId, safeSince, match.getLastSeq(), balls, MatchSummaryDto.from(match));
    }

    private PlayerStatDto findPlayer(List<MatchPlayer> players, Long id) {
        if (id == null) return null;
        return players.stream()
            .filter(p -> Objects.equals(p.getId(), id))
            .findFirst()
            .map(PlayerStatDto::from)
            .orElse(null);
    }
}
