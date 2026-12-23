package com.krikbuzzlive.dto;

import com.krikbuzzlive.entity.Prediction;
import java.time.Instant;

public record PredictionDto(
    Long id,
    String matchId,
    Long userId,
    int cycle,
    int innings,
    int overNumber,
    String bucket,
    Integer actualRuns,
    String actualBucket,
    Integer points,
    boolean scored,
    Instant createdAt,
    Instant scoredAt
) {
    public static PredictionDto from(Prediction p) {
        return new PredictionDto(
            p.getId(), p.getMatchId(), p.getUserId(), p.getCycle(), p.getInnings(),
            p.getOverNumber(), p.getBucket(), p.getActualRuns(), p.getActualBucket(),
            p.getPoints(), p.isScored(), p.getCreatedAt(), p.getScoredAt()
        );
    }
}
