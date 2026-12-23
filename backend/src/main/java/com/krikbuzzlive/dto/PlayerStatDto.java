package com.krikbuzzlive.dto;

import com.krikbuzzlive.entity.MatchPlayer;

public record PlayerStatDto(
    Long id,
    String teamShort,
    String name,
    String role,
    int battingOrder,
    int runsScored,
    int ballsFaced,
    int fours,
    int sixes,
    double strikeRate,
    boolean isOut,
    String dismissalText,
    int ballsBowled,
    String oversBowled,
    int runsConceded,
    int wicketsTaken,
    double economy
) {
    public static PlayerStatDto from(MatchPlayer p) {
        return new PlayerStatDto(
            p.getId(), p.getTeamShort(), p.getName(), p.getPlayerRole(), p.getBattingOrder(),
            p.getRunsScored(), p.getBallsFaced(), p.getFours(), p.getSixes(), p.getStrikeRate(),
            p.isOut(), p.getDismissalText(), p.getBallsBowled(), p.getOversBowled(),
            p.getRunsConceded(), p.getWicketsTaken(), p.getEconomy()
        );
    }
}
