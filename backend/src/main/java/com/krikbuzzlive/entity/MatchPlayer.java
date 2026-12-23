package com.krikbuzzlive.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "match_players", indexes = {
    @Index(name = "idx_match_players_match_team", columnList = "match_id, team_short, batting_order")
})
public class MatchPlayer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false, length = 50)
    private String matchId;

    @Column(name = "team_short", nullable = false, length = 10)
    private String teamShort;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "player_role", nullable = false, length = 30)
    private String playerRole;

    @Column(name = "batting_order", nullable = false)
    private int battingOrder;

    @Column(name = "runs_scored", nullable = false)
    private int runsScored = 0;

    @Column(name = "balls_faced", nullable = false)
    private int ballsFaced = 0;

    @Column(nullable = false)
    private int fours = 0;

    @Column(nullable = false)
    private int sixes = 0;

    @Column(name = "is_out", nullable = false)
    private boolean isOut = false;

    @Column(name = "dismissal_text", length = 160)
    private String dismissalText;

    @Column(name = "balls_bowled", nullable = false)
    private int ballsBowled = 0;

    @Column(name = "runs_conceded", nullable = false)
    private int runsConceded = 0;

    @Column(name = "wickets_taken", nullable = false)
    private int wicketsTaken = 0;

    public MatchPlayer() {}

    public MatchPlayer(String matchId, String teamShort, String name, String playerRole, int battingOrder) {
        this.matchId = matchId;
        this.teamShort = teamShort;
        this.name = name;
        this.playerRole = playerRole;
        this.battingOrder = battingOrder;
    }

    public void resetStats() {
        this.runsScored = 0;
        this.ballsFaced = 0;
        this.fours = 0;
        this.sixes = 0;
        this.isOut = false;
        this.dismissalText = null;
        this.ballsBowled = 0;
        this.runsConceded = 0;
        this.wicketsTaken = 0;
    }

    public double getStrikeRate() {
        if (ballsFaced == 0) return 0.0;
        return Math.round((runsScored * 100.0 / ballsFaced) * 100.0) / 100.0;
    }

    public String getOversBowled() {
        return (ballsBowled / 6) + "." + (ballsBowled % 6);
    }

    public double getEconomy() {
        if (ballsBowled == 0) return 0.0;
        return Math.round((runsConceded / (ballsBowled / 6.0)) * 100.0) / 100.0;
    }

    public Long getId() { return id; }
    public String getMatchId() { return matchId; }
    public void setMatchId(String matchId) { this.matchId = matchId; }
    public String getTeamShort() { return teamShort; }
    public void setTeamShort(String teamShort) { this.teamShort = teamShort; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getPlayerRole() { return playerRole; }
    public void setPlayerRole(String playerRole) { this.playerRole = playerRole; }
    public int getBattingOrder() { return battingOrder; }
    public void setBattingOrder(int battingOrder) { this.battingOrder = battingOrder; }
    public int getRunsScored() { return runsScored; }
    public void setRunsScored(int runsScored) { this.runsScored = runsScored; }
    public int getBallsFaced() { return ballsFaced; }
    public void setBallsFaced(int ballsFaced) { this.ballsFaced = ballsFaced; }
    public int getFours() { return fours; }
    public void setFours(int fours) { this.fours = fours; }
    public int getSixes() { return sixes; }
    public void setSixes(int sixes) { this.sixes = sixes; }
    public boolean isOut() { return isOut; }
    public void setOut(boolean out) { isOut = out; }
    public String getDismissalText() { return dismissalText; }
    public void setDismissalText(String dismissalText) { this.dismissalText = dismissalText; }
    public int getBallsBowled() { return ballsBowled; }
    public void setBallsBowled(int ballsBowled) { this.ballsBowled = ballsBowled; }
    public int getRunsConceded() { return runsConceded; }
    public void setRunsConceded(int runsConceded) { this.runsConceded = runsConceded; }
    public int getWicketsTaken() { return wicketsTaken; }
    public void setWicketsTaken(int wicketsTaken) { this.wicketsTaken = wicketsTaken; }
}
