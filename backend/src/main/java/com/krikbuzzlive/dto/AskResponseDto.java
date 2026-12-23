package com.krikbuzzlive.dto;

import java.time.Instant;
import java.util.List;

public record AskResponseDto(
    String matchId,
    String question,
    String answer,
    boolean grounded,
    boolean aiPowered,
    List<String> sources,
    Instant timestamp
) {}
