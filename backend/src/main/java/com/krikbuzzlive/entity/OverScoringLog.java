package com.krikbuzzlive.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "over_scoring_log", uniqueConstraints = {
    @UniqueConstraint(name = "uq_over_scoring_log", columnNames = {"match_id", "cycle", "innings", "over_number"})
})
public class OverScoringLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false, length = 50)
    private String matchId;

    @Column(nullable = false)
    private int cycle;

    @Column(nullable = false)
    private int innings;

    @Column(name = "over_number", nullable = false)
    private int overNumber;

    @Column(name = "actual_runs", nullable = false)
    private int actualRuns;

    @Column(name = "actual_bucket", nullable = false, length = 10)
    private String actualBucket;

    @Column(name = "scored_predictions", nullable = false)
    private int scoredPredictions = 0;

    @Column(name = "scored_at", nullable = false)
    private Instant scoredAt = Instant.now();

    public OverScoringLog() {}

    public OverScoringLog(String matchId, int cycle, int innings, int overNumber, int actualRuns, String actualBucket, int scoredPredictions) {
        this.matchId = matchId;
        this.cycle = cycle;
        this.innings = innings;
        this.overNumber = overNumber;
        this.actualRuns = actualRuns;
        this.actualBucket = actualBucket;
        this.scoredPredictions = scoredPredictions;
        this.scoredAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getMatchId() { return matchId; }
    public int getCycle() { return cycle; }
    public int getInnings() { return innings; }
    public int getOverNumber() { return overNumber; }
    public int getActualRuns() { return actualRuns; }
    public String getActualBucket() { return actualBucket; }
    public int getScoredPredictions() { return scoredPredictions; }
    public Instant getScoredAt() { return scoredAt; }
}
