package com.krikbuzzlive.service;

import com.krikbuzzlive.dto.LeaderboardEntryDto;
import com.krikbuzzlive.dto.PredictionDto;
import com.krikbuzzlive.dto.PredictionRequest;
import com.krikbuzzlive.entity.*;
import com.krikbuzzlive.exception.ApiException;
import com.krikbuzzlive.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class PredictionService {

    private static final Logger log = LoggerFactory.getLogger(PredictionService.class);
    private static final List<String> BUCKETS = List.of("0-5", "6-10", "11+");

    private final PredictionRepository predictionRepository;
    private final OverScoringLogRepository overScoringLogRepository;
    private final DeliveryRepository deliveryRepository;
    private final MatchRepository matchRepository;
    private final UserRepository userRepository;

    public PredictionService(
        PredictionRepository predictionRepository,
        OverScoringLogRepository overScoringLogRepository,
        DeliveryRepository deliveryRepository,
        MatchRepository matchRepository,
        UserRepository userRepository
    ) {
        this.predictionRepository = predictionRepository;
        this.overScoringLogRepository = overScoringLogRepository;
        this.deliveryRepository = deliveryRepository;
        this.matchRepository = matchRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public PredictionDto placePrediction(String matchId, Long userId, PredictionRequest request) {
        // Acquire row lock on match so over-start locking cannot race with a live delivery commit.
        Match match = matchRepository.findByIdForUpdate(matchId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "Match not found: " + matchId));

        if (!"LIVE".equals(match.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "INNINGS_NOT_OPEN",
                "Predictions are paused while the match status is " + match.getStatus() + ".");
        }

        String bucket = request.bucket().trim();
        if (!BUCKETS.contains(bucket)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BUCKET", "Bucket must be 0-5, 6-10, or 11+.");
        }

        int currentOver = match.getCurrentOverNumber();
        int targetOver = request.overNumber() != null ? request.overNumber() : currentOver + 1;

        if (targetOver < 1 || targetOver > match.getOversLimit()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_OVER",
                "Over number must be between 1 and " + match.getOversLimit() + ".");
        }

        // Lock rule: once the over has started (even 1 delivery recorded), predictions are locked.
        long ballsAlreadyInTargetOver = deliveryRepository.countByMatchIdAndCycleAndInningsAndOverNumber(
            matchId, match.getCycle(), match.getInnings(), targetOver);
        if (targetOver < currentOver || ballsAlreadyInTargetOver > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "OVER_LOCKED",
                "Over " + targetOver + " has already started. Predictions are locked for this over.");
        }

        if (predictionRepository.existsByMatchIdAndUserIdAndCycleAndInningsAndOverNumber(
            matchId, userId, match.getCycle(), match.getInnings(), targetOver)) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_PREDICTION",
                "You have already submitted a prediction for over " + targetOver + ".");
        }

        try {
            Prediction prediction = new Prediction(matchId, userId, match.getCycle(), match.getInnings(), targetOver, bucket);
            Prediction saved = predictionRepository.saveAndFlush(prediction);
            return PredictionDto.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_PREDICTION",
                "You have already submitted a prediction for over " + targetOver + ".");
        }
    }

    @Transactional(readOnly = true)
    public List<PredictionDto> getUserPredictions(String matchId, Long userId) {
        return predictionRepository.findByMatchIdAndUserIdOrderByCreatedAtDesc(matchId, userId)
            .stream()
            .map(PredictionDto::from)
            .toList();
    }

    /**
     * Scores all unscored predictions for a completed over strictly once.
     * Returns an Optional ScoringResult when scoring was performed, or empty if already scored.
     */
    @Transactional
    public Optional<ScoringResult> scoreCompletedOver(String matchId, int cycle, int innings, int overNumber) {
        if (overScoringLogRepository.existsByMatchIdAndCycleAndInningsAndOverNumber(matchId, cycle, innings, overNumber)) {
            return Optional.empty();
        }

        List<Delivery> deliveries = deliveryRepository.findByMatchIdAndCycleAndInningsAndOverNumberOrderBySeqAsc(
            matchId, cycle, innings, overNumber);
        int actualRuns = deliveries.stream().mapToInt(Delivery::getTotalRuns).sum();
        String actualBucket = bucketForRuns(actualRuns);

        List<Prediction> pending = predictionRepository.findByMatchIdAndCycleAndInningsAndOverNumberAndScoredFalse(
            matchId, cycle, innings, overNumber);

        Instant now = Instant.now();
        for (Prediction prediction : pending) {
            int points = calculatePoints(prediction.getBucket(), actualBucket);
            prediction.setActualRuns(actualRuns);
            prediction.setActualBucket(actualBucket);
            prediction.setPoints(points);
            prediction.setScored(true);
            prediction.setScoredAt(now);
        }
        predictionRepository.saveAll(pending);

        try {
            overScoringLogRepository.saveAndFlush(
                new OverScoringLog(matchId, cycle, innings, overNumber, actualRuns, actualBucket, pending.size()));
        } catch (DataIntegrityViolationException ex) {
            // Concurrent transaction already scored this over
            return Optional.empty();
        }

        log.info("Scored over {}.{} (cycle {}) for match {}: {} runs ({}) -> {} predictions",
            innings, overNumber, cycle, matchId, actualRuns, actualBucket, pending.size());
        return Optional.of(new ScoringResult(overNumber, actualRuns, actualBucket, pending.size()));
    }

    @Transactional(readOnly = true)
    public List<LeaderboardEntryDto> getLeaderboard(String matchId) {
        List<Prediction> scored = predictionRepository.findByMatchIdAndScoredTrue(matchId);
        if (scored.isEmpty()) {
            return List.of();
        }

        Map<Long, AggregatedScore> byUser = new HashMap<>();
        for (Prediction p : scored) {
            AggregatedScore agg = byUser.computeIfAbsent(p.getUserId(), k -> new AggregatedScore());
            int pts = p.getPoints() == null ? 0 : p.getPoints();
            agg.totalPoints += pts;
            agg.count++;
            if (pts == 10) agg.exactHits++;
            else if (pts == 3) agg.adjacentHits++;
        }

        Map<Long, String> names = new HashMap<>();
        userRepository.findAllById(byUser.keySet()).forEach(u -> names.put(u.getId(), u.getName()));

        List<Map.Entry<Long, AggregatedScore>> sorted = byUser.entrySet().stream()
            .sorted((a, b) -> {
                int cmp = Integer.compare(b.getValue().totalPoints, a.getValue().totalPoints);
                if (cmp != 0) return cmp;
                cmp = Integer.compare(b.getValue().exactHits, a.getValue().exactHits);
                if (cmp != 0) return cmp;
                return Integer.compare(a.getValue().count, b.getValue().count);
            })
            .toList();

        List<LeaderboardEntryDto> result = new ArrayList<>();
        int rank = 1;
        for (Map.Entry<Long, AggregatedScore> entry : sorted) {
            AggregatedScore agg = entry.getValue();
            double accuracy = agg.count == 0 ? 0.0
                : Math.round(((agg.exactHits + agg.adjacentHits) * 100.0 / agg.count) * 10.0) / 10.0;
            result.add(new LeaderboardEntryDto(
                rank++,
                entry.getKey(),
                names.getOrDefault(entry.getKey(), "Fan #" + entry.getKey()),
                agg.totalPoints,
                agg.count,
                agg.exactHits,
                agg.adjacentHits,
                accuracy
            ));
        }
        return result;
    }

    public static String bucketForRuns(int runs) {
        if (runs <= 5) return "0-5";
        if (runs <= 10) return "6-10";
        return "11+";
    }

    public static int calculatePoints(String predictedBucket, String actualBucket) {
        int predIdx = BUCKETS.indexOf(predictedBucket);
        int actualIdx = BUCKETS.indexOf(actualBucket);
        if (predIdx < 0 || actualIdx < 0) return 0;
        int diff = Math.abs(predIdx - actualIdx);
        if (diff == 0) return 10;
        if (diff == 1) return 3;
        return 0;
    }

    public record ScoringResult(int overNumber, int actualRuns, String actualBucket, int predictionsScored) {}

    private static final class AggregatedScore {
        int totalPoints = 0;
        int count = 0;
        int exactHits = 0;
        int adjacentHits = 0;
    }
}
