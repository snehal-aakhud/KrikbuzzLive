package com.krikbuzzlive.dto;

import com.krikbuzzlive.entity.Match;
import java.time.Instant;

public record MatchSummaryDto(
    String id,
    String title,
    String venue,
    String format,
    int oversLimit,
    String teamAName,
    String teamAShort,
    String teamAColor,
    String teamBName,
    String teamBShort,
    String teamBColor,
    String status,
    int cycle,
    int innings,
    String battingTeam,
    String bowlingTeam,
    int runs,
    int wickets,
    int legalBalls,
    String overs,
    double runRate,
    int extras,
    int wides,
    int noBalls,
    Integer targetRuns,
    String firstInningsSummary,
    int lastSeq,
    int currentOverNumber,
    int nextPredictableOver,
    int partnershipRuns,
    int partnershipBalls,
    String resultText,
    Instant updatedAt
) {
    public static MatchSummaryDto from(Match m) {
        return new MatchSummaryDto(
            m.getId(), m.getTitle(), m.getVenue(), m.getFormat(), m.getOversLimit(),
            m.getTeamAName(), m.getTeamAShort(), m.getTeamAColor(),
            m.getTeamBName(), m.getTeamBShort(), m.getTeamBColor(),
            m.getStatus(), m.getCycle(), m.getInnings(), m.getBattingTeam(), m.getBowlingTeam(),
            m.getRuns(), m.getWickets(), m.getLegalBalls(), m.getOversFormatted(), m.getRunRate(),
            m.getExtras(), m.getWides(), m.getNoBalls(), m.getTargetRuns(), m.getFirstInningsSummary(),
            m.getLastSeq(), m.getCurrentOverNumber(), m.getNextPredictableOver(),
            m.getPartnershipRuns(), m.getPartnershipBalls(), m.getResultText(), m.getUpdatedAt()
        );
    }
}
