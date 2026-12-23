package com.krikbuzzlive.dto;

import java.util.List;

public record MatchDetailDto(
    MatchSummaryDto match,
    PlayerStatDto striker,
    PlayerStatDto nonStriker,
    PlayerStatDto currentBowler,
    List<PlayerStatDto> battingCard,
    List<PlayerStatDto> bowlingCard,
    List<DeliveryDto> currentOverBalls,
    List<DeliveryDto> recentBalls
) {}
