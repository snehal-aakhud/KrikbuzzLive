package com.krikbuzzlive.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "deliveries",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_deliveries_match_seq", columnNames = {"match_id", "seq"})
    },
    indexes = {
        @Index(name = "idx_deliveries_match_over", columnList = "match_id, cycle, innings, over_number"),
        @Index(name = "idx_deliveries_match_seq", columnList = "match_id, seq")
    }
)
public class Delivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false, length = 50)
    private String matchId;

    @Column(nullable = false)
    private int seq;

    @Column(nullable = false)
    private int cycle;

    @Column(nullable = false)
    private int innings;

    @Column(name = "over_number", nullable = false)
    private int overNumber;

    @Column(name = "ball_in_over", nullable = false)
    private int ballInOver;

    @Column(name = "over_label", nullable = false, length = 16)
    private String overLabel;

    @Column(name = "batting_team", nullable = false, length = 10)
    private String battingTeam;

    @Column(name = "bowling_team", nullable = false, length = 10)
    private String bowlingTeam;

    @Column(name = "batter_id", nullable = false)
    private Long batterId;

    @Column(name = "batter_name", nullable = false, length = 100)
    private String batterName;

    @Column(name = "bowler_id", nullable = false)
    private Long bowlerId;

    @Column(name = "bowler_name", nullable = false, length = 100)
    private String bowlerName;

    @Column(name = "runs_off_bat", nullable = false)
    private int runsOffBat;

    @Column(name = "extra_runs", nullable = false)
    private int extraRuns;

    @Column(name = "total_runs", nullable = false)
    private int totalRuns;

    @Column(name = "extra_type", length = 16)
    private String extraType;

    @Column(name = "is_legal", nullable = false)
    private boolean isLegal;

    @Column(name = "is_wicket", nullable = false)
    private boolean isWicket;

    @Column(name = "wicket_type", length = 30)
    private String wicketType;

    @Column(name = "dismissed_player", length = 100)
    private String dismissedPlayer;

    @Column(name = "event_label", nullable = false, length = 16)
    private String eventLabel;

    @Column(name = "score_runs", nullable = false)
    private int scoreRuns;

    @Column(name = "score_wickets", nullable = false)
    private int scoreWickets;

    @Column(name = "score_overs", nullable = false, length = 16)
    private String scoreOvers;

    @Column(name = "run_rate", nullable = false)
    private double runRate;

    @Column(columnDefinition = "TEXT")
    private String commentary;

    @Column(name = "commentary_source", nullable = false, length = 24)
    private String commentarySource = "PENDING";

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Delivery() {}

    public Long getId() { return id; }
    public String getMatchId() { return matchId; }
    public void setMatchId(String matchId) { this.matchId = matchId; }
    public int getSeq() { return seq; }
    public void setSeq(int seq) { this.seq = seq; }
    public int getCycle() { return cycle; }
    public void setCycle(int cycle) { this.cycle = cycle; }
    public int getInnings() { return innings; }
    public void setInnings(int innings) { this.innings = innings; }
    public int getOverNumber() { return overNumber; }
    public void setOverNumber(int overNumber) { this.overNumber = overNumber; }
    public int getBallInOver() { return ballInOver; }
    public void setBallInOver(int ballInOver) { this.ballInOver = ballInOver; }
    public String getOverLabel() { return overLabel; }
    public void setOverLabel(String overLabel) { this.overLabel = overLabel; }
    public String getBattingTeam() { return battingTeam; }
    public void setBattingTeam(String battingTeam) { this.battingTeam = battingTeam; }
    public String getBowlingTeam() { return bowlingTeam; }
    public void setBowlingTeam(String bowlingTeam) { this.bowlingTeam = bowlingTeam; }
    public Long getBatterId() { return batterId; }
    public void setBatterId(Long batterId) { this.batterId = batterId; }
    public String getBatterName() { return batterName; }
    public void setBatterName(String batterName) { this.batterName = batterName; }
    public Long getBowlerId() { return bowlerId; }
    public void setBowlerId(Long bowlerId) { this.bowlerId = bowlerId; }
    public String getBowlerName() { return bowlerName; }
    public void setBowlerName(String bowlerName) { this.bowlerName = bowlerName; }
    public int getRunsOffBat() { return runsOffBat; }
    public void setRunsOffBat(int runsOffBat) { this.runsOffBat = runsOffBat; }
    public int getExtraRuns() { return extraRuns; }
    public void setExtraRuns(int extraRuns) { this.extraRuns = extraRuns; }
    public int getTotalRuns() { return totalRuns; }
    public void setTotalRuns(int totalRuns) { this.totalRuns = totalRuns; }
    public String getExtraType() { return extraType; }
    public void setExtraType(String extraType) { this.extraType = extraType; }
    public boolean isLegal() { return isLegal; }
    public void setLegal(boolean legal) { isLegal = legal; }
    public boolean isWicket() { return isWicket; }
    public void setWicket(boolean wicket) { isWicket = wicket; }
    public String getWicketType() { return wicketType; }
    public void setWicketType(String wicketType) { this.wicketType = wicketType; }
    public String getDismissedPlayer() { return dismissedPlayer; }
    public void setDismissedPlayer(String dismissedPlayer) { this.dismissedPlayer = dismissedPlayer; }
    public String getEventLabel() { return eventLabel; }
    public void setEventLabel(String eventLabel) { this.eventLabel = eventLabel; }
    public int getScoreRuns() { return scoreRuns; }
    public void setScoreRuns(int scoreRuns) { this.scoreRuns = scoreRuns; }
    public int getScoreWickets() { return scoreWickets; }
    public void setScoreWickets(int scoreWickets) { this.scoreWickets = scoreWickets; }
    public String getScoreOvers() { return scoreOvers; }
    public void setScoreOvers(String scoreOvers) { this.scoreOvers = scoreOvers; }
    public double getRunRate() { return runRate; }
    public void setRunRate(double runRate) { this.runRate = runRate; }
    public String getCommentary() { return commentary; }
    public void setCommentary(String commentary) { this.commentary = commentary; }
    public String getCommentarySource() { return commentarySource; }
    public void setCommentarySource(String commentarySource) { this.commentarySource = commentarySource; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
