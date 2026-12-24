package com.krikbuzzlive.repository;

import com.krikbuzzlive.entity.Delivery;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {
    List<Delivery> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId, int sinceSeq);
    List<Delivery> findByMatchIdAndSeqGreaterThanOrderBySeqDesc(String matchId, int sinceSeq, Pageable pageable);
    List<Delivery> findByMatchIdAndSeqGreaterThanAndSeqLessThanOrderBySeqAsc(String matchId, int sinceSeq, int beforeSeq, Pageable pageable);
    List<Delivery> findByMatchIdOrderBySeqDesc(String matchId, Pageable pageable);
    List<Delivery> findByMatchIdAndCycleAndInningsAndOverNumberOrderBySeqAsc(String matchId, int cycle, int innings, int overNumber);
    List<Delivery> findByMatchIdAndCycleAndInningsOrderBySeqAsc(String matchId, int cycle, int innings);
    List<Delivery> findByMatchIdAndCycleOrderBySeqAsc(String matchId, int cycle);
    Optional<Delivery> findByMatchIdAndSeq(String matchId, int seq);
    long countByMatchIdAndCycleAndInningsAndOverNumber(String matchId, int cycle, int innings, int overNumber);

    @Query("""
        SELECT d.innings,
               d.battingTeam,
               d.batterId,
               d.batterName,
               COALESCE(SUM(d.runsOffBat), 0),
               SUM(CASE WHEN d.extraType IS NULL OR d.extraType <> 'WIDE' THEN 1 ELSE 0 END),
               SUM(CASE WHEN d.runsOffBat = 4 THEN 1 ELSE 0 END),
               SUM(CASE WHEN d.runsOffBat = 6 THEN 1 ELSE 0 END),
               SUM(CASE WHEN d.isWicket = true THEN 1 ELSE 0 END)
        FROM Delivery d
        WHERE d.matchId = :matchId AND d.cycle = :cycle
        GROUP BY d.innings, d.battingTeam, d.batterId, d.batterName
        ORDER BY d.innings ASC, COALESCE(SUM(d.runsOffBat), 0) DESC,
                 SUM(CASE WHEN d.extraType IS NULL OR d.extraType <> 'WIDE' THEN 1 ELSE 0 END) ASC,
                 d.batterName ASC
        """)
    List<Object[]> aggregateBattingByInnings(@Param("matchId") String matchId, @Param("cycle") int cycle);

    @Query("""
        SELECT d.innings,
               d.bowlingTeam,
               d.bowlerId,
               d.bowlerName,
               SUM(CASE WHEN d.isLegal = true THEN 1 ELSE 0 END),
               COALESCE(SUM(d.totalRuns), 0),
               SUM(CASE WHEN d.isWicket = true AND (d.wicketType IS NULL OR d.wicketType <> 'RUN_OUT') THEN 1 ELSE 0 END)
        FROM Delivery d
        WHERE d.matchId = :matchId AND d.cycle = :cycle
        GROUP BY d.innings, d.bowlingTeam, d.bowlerId, d.bowlerName
        ORDER BY d.innings ASC,
                 SUM(CASE WHEN d.isWicket = true AND (d.wicketType IS NULL OR d.wicketType <> 'RUN_OUT') THEN 1 ELSE 0 END) DESC,
                 COALESCE(SUM(d.totalRuns), 0) ASC,
                 d.bowlerName ASC
        """)
    List<Object[]> aggregateBowlingByInnings(@Param("matchId") String matchId, @Param("cycle") int cycle);

    @Query("""
        SELECT d.innings,
               d.battingTeam,
               d.bowlingTeam,
               COALESCE(SUM(d.totalRuns), 0),
               SUM(CASE WHEN d.isLegal = true THEN 1 ELSE 0 END),
               SUM(CASE WHEN d.isWicket = true THEN 1 ELSE 0 END),
               SUM(CASE WHEN d.isWicket = true AND d.wicketType = 'RUN_OUT' THEN 1 ELSE 0 END),
               SUM(CASE WHEN d.isWicket = true AND (d.wicketType IS NULL OR d.wicketType <> 'RUN_OUT') THEN 1 ELSE 0 END),
               COALESCE(SUM(d.extraRuns), 0),
               SUM(CASE WHEN d.extraType = 'WIDE' THEN d.extraRuns ELSE 0 END),
               SUM(CASE WHEN d.extraType = 'NO_BALL' THEN d.extraRuns ELSE 0 END),
               SUM(CASE WHEN d.extraType = 'NO_BALL' THEN 1 ELSE 0 END),
               SUM(CASE WHEN d.runsOffBat = 4 THEN 1 ELSE 0 END),
               SUM(CASE WHEN d.runsOffBat = 6 THEN 1 ELSE 0 END)
        FROM Delivery d
        WHERE d.matchId = :matchId AND d.cycle = :cycle
        GROUP BY d.innings, d.battingTeam, d.bowlingTeam
        ORDER BY d.innings ASC
        """)
    List<Object[]> aggregateInningsSummaries(@Param("matchId") String matchId, @Param("cycle") int cycle);

    @Query("""
        SELECT d FROM Delivery d
        WHERE d.matchId = :matchId AND d.cycle = :cycle AND d.isWicket = true
        ORDER BY d.innings ASC, d.seq ASC
        """)
    List<Delivery> findWicketsByMatchIdAndCycle(@Param("matchId") String matchId, @Param("cycle") int cycle);
}
