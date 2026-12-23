package com.krikbuzzlive.repository;

import com.krikbuzzlive.entity.OverScoringLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OverScoringLogRepository extends JpaRepository<OverScoringLog, Long> {
    boolean existsByMatchIdAndCycleAndInningsAndOverNumber(String matchId, int cycle, int innings, int overNumber);
}
