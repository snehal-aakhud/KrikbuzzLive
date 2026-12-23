package com.krikbuzzlive.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "matches")
public class Match {

    @Id
    @Column(length = 50)
    private String id;

    @Column(nullable = false, length = 160)
    private String title;

    @Column(nullable = false, length = 160)
    private String venue;

    @Column(nullable = false, length = 20)
    private String format;

    @Column(name = "overs_limit", nullable = false)
    private int oversLimit = 20;

    @Column(name = "team_a_name", nullable = false, length = 80)
    private String teamAName;

    @Column(name = "team_a_short", nullable = false, length = 10)
    private String teamAShort;

    @Column(name = "team_a_color", nullable = false, length = 20)
    private String teamAColor;

    @Column(name = "team_b_name", nullable = false, length = 80)
    private String teamBName;

    @Column(name = "team_b_short", nullable = false, length = 10)
    private String teamBShort;

    @Column(name = "team_b_color", nullable = false, length = 20)
    private String teamBColor;

    @Column(nullable = false, length = 24)
    private String status = "LIVE";

    @Column(nullable = false)
    private int cycle = 1;

    @Column(nullable = false)
    private int innings = 1;

    @Column(name = "batting_team", nullable = false, length = 10)
    private String battingTeam;

    @Column(name = "bowling_team", nullable = false, length = 10)
    private String bowlingTeam;

    @Column(nullable = false)
    private int runs = 0;

    @Column(nullable = false)
    private int wickets = 0;

    @Column(name = "legal_balls", nullable = false)
    private int legalBalls = 0;

    @Column(nullable = false)
    private int extras = 0;

    @Column(nullable = false)
    private int wides = 0;

    @Column(name = "no_balls", nullable = false)
    private int noBalls = 0;

    @Column(name = "target_runs")
    private Integer targetRuns;

    @Column(name = "first_innings_summary", length = 120)
    private String firstInningsSummary;

    @Column(name = "last_seq", nullable = false)
    private int lastSeq = 0;

    @Column(name = "striker_id")
    private Long strikerId;

    @Column(name = "non_striker_id")
    private Long nonStrikerId;

    @Column(name = "bowler_id")
    private Long bowlerId;

    @Column(name = "next_batter_index", nullable = false)
    private int nextBatterIndex = 3;

    @Column(name = "partnership_runs", nullable = false)
    private int partnershipRuns = 0;

    @Column(name = "partnership_balls", nullable = false)
    private int partnershipBalls = 0;

    @Column(name = "result_text", length = 240)
    private String resultText;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Match() {}

    public String getOversFormatted() {
        return (legalBalls / 6) + "." + (legalBalls % 6);
    }

    public double getRunRate() {
        if (legalBalls == 0) {
            return 0.0;
        }
        double overs = legalBalls / 6.0;
        return Math.round((runs / overs) * 100.0) / 100.0;
    }

    public int getCurrentOverNumber() {
        return (legalBalls / 6) + 1;
    }

    public int getNextPredictableOver() {
        int next = getCurrentOverNumber() + 1;
        return Math.min(next, oversLimit);
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getVenue() { return venue; }
    public void setVenue(String venue) { this.venue = venue; }
    public String getFormat() { return format; }
    public void setFormat(String format) { this.format = format; }
    public int getOversLimit() { return oversLimit; }
    public void setOversLimit(int oversLimit) { this.oversLimit = oversLimit; }
    public String getTeamAName() { return teamAName; }
    public void setTeamAName(String teamAName) { this.teamAName = teamAName; }
    public String getTeamAShort() { return teamAShort; }
    public void setTeamAShort(String teamAShort) { this.teamAShort = teamAShort; }
    public String getTeamAColor() { return teamAColor; }
    public void setTeamAColor(String teamAColor) { this.teamAColor = teamAColor; }
    public String getTeamBName() { return teamBName; }
    public void setTeamBName(String teamBName) { this.teamBName = teamBName; }
    public String getTeamBShort() { return teamBShort; }
    public void setTeamBShort(String teamBShort) { this.teamBShort = teamBShort; }
    public String getTeamBColor() { return teamBColor; }
    public void setTeamBColor(String teamBColor) { this.teamBColor = teamBColor; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public int getCycle() { return cycle; }
    public void setCycle(int cycle) { this.cycle = cycle; }
    public int getInnings() { return innings; }
    public void setInnings(int innings) { this.innings = innings; }
    public String getBattingTeam() { return battingTeam; }
    public void setBattingTeam(String battingTeam) { this.battingTeam = battingTeam; }
    public String getBowlingTeam() { return bowlingTeam; }
    public void setBowlingTeam(String bowlingTeam) { this.bowlingTeam = bowlingTeam; }
    public int getRuns() { return runs; }
    public void setRuns(int runs) { this.runs = runs; }
    public int getWickets() { return wickets; }
    public void setWickets(int wickets) { this.wickets = wickets; }
    public int getLegalBalls() { return legalBalls; }
    public void setLegalBalls(int legalBalls) { this.legalBalls = legalBalls; }
    public int getExtras() { return extras; }
    public void setExtras(int extras) { this.extras = extras; }
    public int getWides() { return wides; }
    public void setWides(int wides) { this.wides = wides; }
    public int getNoBalls() { return noBalls; }
    public void setNoBalls(int noBalls) { this.noBalls = noBalls; }
    public Integer getTargetRuns() { return targetRuns; }
    public void setTargetRuns(Integer targetRuns) { this.targetRuns = targetRuns; }
    public String getFirstInningsSummary() { return firstInningsSummary; }
    public void setFirstInningsSummary(String firstInningsSummary) { this.firstInningsSummary = firstInningsSummary; }
    public int getLastSeq() { return lastSeq; }
    public void setLastSeq(int lastSeq) { this.lastSeq = lastSeq; }
    public Long getStrikerId() { return strikerId; }
    public void setStrikerId(Long strikerId) { this.strikerId = strikerId; }
    public Long getNonStrikerId() { return nonStrikerId; }
    public void setNonStrikerId(Long nonStrikerId) { this.nonStrikerId = nonStrikerId; }
    public Long getBowlerId() { return bowlerId; }
    public void setBowlerId(Long bowlerId) { this.bowlerId = bowlerId; }
    public int getNextBatterIndex() { return nextBatterIndex; }
    public void setNextBatterIndex(int nextBatterIndex) { this.nextBatterIndex = nextBatterIndex; }
    public int getPartnershipRuns() { return partnershipRuns; }
    public void setPartnershipRuns(int partnershipRuns) { this.partnershipRuns = partnershipRuns; }
    public int getPartnershipBalls() { return partnershipBalls; }
    public void setPartnershipBalls(int partnershipBalls) { this.partnershipBalls = partnershipBalls; }
    public String getResultText() { return resultText; }
    public void setResultText(String resultText) { this.resultText = resultText; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
