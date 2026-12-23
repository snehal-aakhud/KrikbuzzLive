package com.krikbuzzlive.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "predictions",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_predictions_user_over", columnNames = {"match_id", "user_id", "cycle", "innings", "over_number"})
    },
    indexes = {
        @Index(name = "idx_predictions_scoring", columnList = "match_id, cycle, innings, over_number, scored"),
        @Index(name = "idx_predictions_leaderboard", columnList = "match_id, user_id, scored")
    }
)
public class Prediction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false, length = 50)
    private String matchId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false)
    private int cycle;

    @Column(nullable = false)
    private int innings;

    @Column(name = "over_number", nullable = false)
    private int overNumber;

    @Column(nullable = false, length = 10)
    private String bucket;

    @Column(name = "actual_runs")
    private Integer actualRuns;

    @Column(name = "actual_bucket", length = 10)
    private String actualBucket;

    @Column
    private Integer points;

    @Column(nullable = false)
    private boolean scored = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "scored_at")
    private Instant scoredAt;

    public Prediction() {}

    public Prediction(String matchId, Long userId, int cycle, int innings, int overNumber, String bucket) {
        this.matchId = matchId;
        this.userId = userId;
        this.cycle = cycle;
        this.innings = innings;
        this.overNumber = overNumber;
        this.bucket = bucket;
        this.scored = false;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getMatchId() { return matchId; }
    public Long getUserId() { return userId; }
    public int getCycle() { return cycle; }
    public int getInnings() { return innings; }
    public int getOverNumber() { return overNumber; }
    public String getBucket() { return bucket; }
    public Integer getActualRuns() { return actualRuns; }
    public void setActualRuns(Integer actualRuns) { this.actualRuns = actualRuns; }
    public String getActualBucket() { return actualBucket; }
    public void setActualBucket(String actualBucket) { this.actualBucket = actualBucket; }
    public Integer getPoints() { return points; }
    public void setPoints(Integer points) { this.points = points; }
    public boolean isScored() { return scored; }
    public void setScored(boolean scored) { this.scored = scored; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getScoredAt() { return scoredAt; }
    public void setScoredAt(Instant scoredAt) { this.scoredAt = scoredAt; }
}
