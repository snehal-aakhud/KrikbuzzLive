package com.krikbuzzlive.dto;

import com.krikbuzzlive.entity.Delivery;
import java.time.Instant;

public record DeliveryDto(
    Long id,
    String matchId,
    int seq,
    int cycle,
    int innings,
    int overNumber,
    int ballInOver,
    String overLabel,
    String battingTeam,
    String bowlingTeam,
    String batterName,
    String bowlerName,
    int runsOffBat,
    int extraRuns,
    int totalRuns,
    String extraType,
    boolean legal,
    boolean wicket,
    String wicketType,
    String dismissedPlayer,
    String eventLabel,
    int scoreRuns,
    int scoreWickets,
    String scoreOvers,
    double runRate,
    String commentary,
    String commentarySource,
    Instant createdAt
) {
    public static DeliveryDto from(Delivery d) {
        return new DeliveryDto(
            d.getId(), d.getMatchId(), d.getSeq(), d.getCycle(), d.getInnings(),
            d.getOverNumber(), d.getBallInOver(), d.getOverLabel(),
            d.getBattingTeam(), d.getBowlingTeam(), d.getBatterName(), d.getBowlerName(),
            d.getRunsOffBat(), d.getExtraRuns(), d.getTotalRuns(), d.getExtraType(),
            d.isLegal(), d.isWicket(), d.getWicketType(), d.getDismissedPlayer(),
            d.getEventLabel(), d.getScoreRuns(), d.getScoreWickets(), d.getScoreOvers(),
            d.getRunRate(), d.getCommentary(), d.getCommentarySource(), d.getCreatedAt()
        );
    }
}
