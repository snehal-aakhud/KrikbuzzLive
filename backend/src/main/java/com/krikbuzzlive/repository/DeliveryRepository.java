package com.krikbuzzlive.repository;

import com.krikbuzzlive.entity.Delivery;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {
    List<Delivery> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId, int sinceSeq);
    List<Delivery> findByMatchIdOrderBySeqDesc(String matchId, Pageable pageable);
    List<Delivery> findByMatchIdAndCycleAndInningsAndOverNumberOrderBySeqAsc(String matchId, int cycle, int innings, int overNumber);
    List<Delivery> findByMatchIdAndCycleAndInningsOrderBySeqAsc(String matchId, int cycle, int innings);
    Optional<Delivery> findByMatchIdAndSeq(String matchId, int seq);
    long countByMatchIdAndCycleAndInningsAndOverNumber(String matchId, int cycle, int innings, int overNumber);
}
