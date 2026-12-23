package com.krikbuzzlive.dto;

import java.util.List;

public record SimulateResponseDto(
    String matchId,
    int simulatedCount,
    List<DeliveryDto> balls,
    MatchSummaryDto match
) {}
