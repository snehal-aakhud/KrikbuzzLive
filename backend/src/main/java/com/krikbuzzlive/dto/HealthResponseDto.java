package com.krikbuzzlive.dto;

import java.time.Instant;

public record HealthResponseDto(
    String status,
    String database,
    boolean simulatorRunning,
    long activeMatches,
    boolean aiConfigured,
    int connectedWsClients,
    Instant timestamp
) {}
