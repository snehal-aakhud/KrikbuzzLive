package com.krikbuzzlive.dto;

public record LeaderboardEntryDto(
    int rank,
    Long userId,
    String name,
    int totalPoints,
    int predictionsCount,
    int exactHits,
    int adjacentHits,
    double accuracyPercent
) {}
