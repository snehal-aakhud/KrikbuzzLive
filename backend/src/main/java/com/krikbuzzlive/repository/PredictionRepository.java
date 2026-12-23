package com.krikbuzzlive.repository;

import com.krikbuzzlive.entity.Prediction;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface PredictionRepository extends JpaRepository<Prediction, Long> {
    boolean existsByMatchIdAndUserIdAndCycleAndInningsAndOverNumber(
        String matchId, Long userId, int cycle, int innings, int overNumber);

    List<Prediction> findByMatchIdAndCycleAndInningsAndOverNumberAndScoredFalse(
        String matchId, int cycle, int innings, int overNumber);

    List<Prediction> findByMatchIdAndUserIdOrderByCreatedAtDesc(String matchId, Long userId);

    List<Prediction> findByMatchIdAndScoredTrue(String matchId);

    Optional<Prediction> findByMatchIdAndUserIdAndCycleAndInningsAndOverNumber(
        String matchId, Long userId, int cycle, int innings, int overNumber);
}
