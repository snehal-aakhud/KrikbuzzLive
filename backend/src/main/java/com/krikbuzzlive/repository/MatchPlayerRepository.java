package com.krikbuzzlive.repository;

import com.krikbuzzlive.entity.MatchPlayer;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MatchPlayerRepository extends JpaRepository<MatchPlayer, Long> {
    List<MatchPlayer> findByMatchIdAndTeamShortOrderByBattingOrderAsc(String matchId, String teamShort);
    List<MatchPlayer> findByMatchIdOrderByTeamShortAscBattingOrderAsc(String matchId);
}
