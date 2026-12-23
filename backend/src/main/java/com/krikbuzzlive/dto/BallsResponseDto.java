package com.krikbuzzlive.dto;

import java.util.List;

public record BallsResponseDto(
    String matchId,
    int since,
    int lastSeq,
    List<DeliveryDto> balls,
    MatchSummaryDto match
) {}
