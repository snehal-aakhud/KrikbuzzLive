package com.krikbuzzlive.service;

import com.krikbuzzlive.entity.Delivery;
import com.krikbuzzlive.entity.Match;
import com.krikbuzzlive.entity.MatchPlayer;
import com.krikbuzzlive.repository.DeliveryRepository;
import com.krikbuzzlive.repository.MatchPlayerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Single authoritative source of truth for match, innings, batter, bowler, wicket,
 * boundary, and extras statistics. All numeric stats are aggregated from the `deliveries`
 * table scoped to (matchId, cycle) so the live scorecard and Ask the Match always agree.
 */
@Service
public class MatchStatsService {

    private final DeliveryRepository deliveryRepository;
    private final MatchPlayerRepository playerRepository;

    public MatchStatsService(DeliveryRepository deliveryRepository, MatchPlayerRepository playerRepository) {
        this.deliveryRepository = deliveryRepository;
        this.playerRepository = playerRepository;
    }

    @Transactional(readOnly = true)
    public MatchStatsSnapshot compute(Match match) {
        String matchId = match.getId();
        int cycle = match.getCycle();

        List<MatchPlayer> roster = playerRepository.findByMatchIdOrderByTeamShortAscBattingOrderAsc(matchId);
        List<Delivery> wicketDeliveries = deliveryRepository.findWicketsByMatchIdAndCycle(matchId, cycle);

        // Map dismissals from actual delivery rows: (innings, batterId) -> dismissal text
        Map<String, String> dismissalByInningsAndBatter = new HashMap<>();
        List<WicketRecord> allWickets = new ArrayList<>();
        for (Delivery d : wicketDeliveries) {
            String text = (d.getWicketType() != null ? d.getWicketType() : "OUT") + " b " + d.getBowlerName();
            dismissalByInningsAndBatter.put(key(d.getInnings(), d.getBatterId()), text);
            allWickets.add(new WicketRecord(
                d.getInnings(),
                d.getBattingTeam(),
                d.getBowlingTeam(),
                d.getSeq(),
                d.getOverLabel(),
                d.getDismissedPlayer() != null ? d.getDismissedPlayer() : d.getBatterName(),
                d.getBatterId(),
                d.getBowlerName(),
                d.getWicketType()
            ));
        }

        // 1. Authoritative SQL aggregation for batting per innings
        List<BatterAgg> allBattingByInnings = new ArrayList<>();
        for (Object[] row : deliveryRepository.aggregateBattingByInnings(matchId, cycle)) {
            int innings = toInt(row[0]);
            String team = (String) row[1];
            Long batterId = toLong(row[2]);
            String batterName = (String) row[3];
            int runs = toInt(row[4]);
            int balls = toInt(row[5]);
            int fours = toInt(row[6]);
            int sixes = toInt(row[7]);
            boolean out = toInt(row[8]) > 0;
            String dismissal = out ? dismissalByInningsAndBatter.getOrDefault(key(innings, batterId), "OUT") : null;
            allBattingByInnings.add(new BatterAgg(innings, team, batterId, batterName, runs, balls, fours, sixes, out, dismissal));
        }

        // 2. Authoritative SQL aggregation for bowling per innings
        List<BowlerAgg> allBowlingByInnings = new ArrayList<>();
        for (Object[] row : deliveryRepository.aggregateBowlingByInnings(matchId, cycle)) {
            int innings = toInt(row[0]);
            String team = (String) row[1];
            Long bowlerId = toLong(row[2]);
            String bowlerName = (String) row[3];
            int legalBalls = toInt(row[4]);
            int runsConceded = toInt(row[5]);
            int wicketsTaken = toInt(row[6]);
            allBowlingByInnings.add(new BowlerAgg(innings, team, bowlerId, bowlerName, legalBalls, runsConceded, wicketsTaken));
        }

        // 3. Authoritative SQL aggregation for innings totals, wickets, extras, boundaries
        Map<Integer, InningsSummary> inningsSummaries = new LinkedHashMap<>();
        for (Object[] row : deliveryRepository.aggregateInningsSummaries(matchId, cycle)) {
            int innings = toInt(row[0]);
            inningsSummaries.put(innings, new InningsSummary(
                innings,
                (String) row[1],
                (String) row[2],
                toInt(row[3]),
                toInt(row[4]),
                toInt(row[5]),
                toInt(row[6]),
                toInt(row[7]),
                toInt(row[8]),
                toInt(row[9]),
                toInt(row[10]),
                toInt(row[11]),
                toInt(row[12]),
                toInt(row[13])
            ));
        }

        // Full-match rankings across ALL innings of the current cycle (sorted DESC by runs, ASC by balls)
        List<BatterAgg> fullMatchBattingRanked = aggregateFullMatchBatting(allBattingByInnings);
        List<BowlerAgg> fullMatchBowlingRanked = aggregateFullMatchBowling(allBowlingByInnings);

        // Current innings rankings
        List<BatterAgg> currentInningsBattingRanked = allBattingByInnings.stream()
            .filter(b -> b.innings() == match.getInnings())
            .sorted(BATTER_RANK_ORDER)
            .toList();

        List<BowlerAgg> currentInningsBowlingRanked = allBowlingByInnings.stream()
            .filter(b -> b.innings() == match.getInnings())
            .sorted(BOWLER_RANK_ORDER)
            .toList();

        InningsSummary currentInningsSummary = inningsSummaries.getOrDefault(
            match.getInnings(),
            new InningsSummary(match.getInnings(), match.getBattingTeam(), match.getBowlingTeam(),
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
        );

        FullMatchSummary fullMatchSummary = computeFullMatchSummary(inningsSummaries.values());

        Map<Long, BatterAgg> currentBatterById = new HashMap<>();
        for (BatterAgg b : currentInningsBattingRanked) {
            currentBatterById.put(b.playerId(), b);
        }

        Map<Long, BowlerAgg> currentBowlerById = new HashMap<>();
        for (BowlerAgg b : currentInningsBowlingRanked) {
            currentBowlerById.put(b.playerId(), b);
        }

        return new MatchStatsSnapshot(
            match.getId(),
            match.getCycle(),
            match.getInnings(),
            roster,
            inningsSummaries,
            currentInningsSummary,
            fullMatchSummary,
            allBattingByInnings,
            allBowlingByInnings,
            currentInningsBattingRanked,
            currentInningsBowlingRanked,
            fullMatchBattingRanked,
            fullMatchBowlingRanked,
            currentBatterById,
            currentBowlerById,
            allWickets
        );
    }

    private List<BatterAgg> aggregateFullMatchBatting(List<BatterAgg> perInnings) {
        Map<Long, BatterAccumulator> byPlayer = new HashMap<>();
        for (BatterAgg b : perInnings) {
            BatterAccumulator acc = byPlayer.computeIfAbsent(b.playerId(),
                id -> new BatterAccumulator(b.innings(), b.teamShort(), b.playerId(), b.name()));
            acc.runs += b.runs();
            acc.balls += b.balls();
            acc.fours += b.fours();
            acc.sixes += b.sixes();
            acc.out = acc.out || b.out();
            if (b.dismissalText() != null) acc.dismissalText = b.dismissalText();
            acc.inningsCount++;
            if (acc.inningsCount > 1) acc.primaryInnings = 0; // 0 indicates aggregated across multiple innings
        }
        return byPlayer.values().stream()
            .map(a -> new BatterAgg(a.primaryInnings, a.teamShort, a.playerId, a.name,
                a.runs, a.balls, a.fours, a.sixes, a.out, a.dismissalText))
            .sorted(BATTER_RANK_ORDER)
            .toList();
    }

    private List<BowlerAgg> aggregateFullMatchBowling(List<BowlerAgg> perInnings) {
        Map<Long, BowlerAccumulator> byPlayer = new HashMap<>();
        for (BowlerAgg b : perInnings) {
            BowlerAccumulator acc = byPlayer.computeIfAbsent(b.playerId(),
                id -> new BowlerAccumulator(b.innings(), b.teamShort(), b.playerId(), b.name()));
            acc.legalBalls += b.legalBalls();
            acc.runsConceded += b.runsConceded();
            acc.wicketsTaken += b.wicketsTaken();
            acc.inningsCount++;
            if (acc.inningsCount > 1) acc.primaryInnings = 0;
        }
        return byPlayer.values().stream()
            .map(a -> new BowlerAgg(a.primaryInnings, a.teamShort, a.playerId, a.name,
                a.legalBalls, a.runsConceded, a.wicketsTaken))
            .sorted(BOWLER_RANK_ORDER)
            .toList();
    }

    private FullMatchSummary computeFullMatchSummary(Collection<InningsSummary> summaries) {
        int runs = 0, legalBalls = 0, wickets = 0, runOuts = 0, bowlerWickets = 0;
        int extras = 0, wideRuns = 0, noBallRuns = 0, noBallCount = 0, fours = 0, sixes = 0;
        for (InningsSummary s : summaries) {
            runs += s.totalRuns();
            legalBalls += s.legalBalls();
            wickets += s.wicketsFallen();
            runOuts += s.runOuts();
            bowlerWickets += s.bowlerWickets();
            extras += s.extras();
            wideRuns += s.wideRuns();
            noBallRuns += s.noBallRuns();
            noBallCount += s.noBallCount();
            fours += s.fours();
            sixes += s.sixes();
        }
        return new FullMatchSummary(runs, legalBalls, wickets, runOuts, bowlerWickets,
            extras, wideRuns, noBallRuns, noBallCount, fours, sixes, summaries.size());
    }

    public static final Comparator<BatterAgg> BATTER_RANK_ORDER =
        Comparator.comparingInt(BatterAgg::runs).reversed()
            .thenComparingInt(BatterAgg::balls)
            .thenComparing(BatterAgg::name);

    public static final Comparator<BowlerAgg> BOWLER_RANK_ORDER =
        Comparator.comparingInt(BowlerAgg::wicketsTaken).reversed()
            .thenComparingInt(BowlerAgg::runsConceded)
            .thenComparingInt(BowlerAgg::legalBalls)
            .thenComparing(BowlerAgg::name);

    public static String formatOvers(int legalBalls) {
        return (legalBalls / 6) + "." + (legalBalls % 6);
    }

    public static double computeStrikeRate(int runs, int balls) {
        if (balls <= 0) return 0.0;
        return Math.round((runs * 100.0 / balls) * 100.0) / 100.0;
    }

    public static double computeEconomy(int runsConceded, int legalBalls) {
        if (legalBalls <= 0) return 0.0;
        return Math.round((runsConceded / (legalBalls / 6.0)) * 100.0) / 100.0;
    }

    public static double computeRunRate(int runs, int legalBalls) {
        if (legalBalls <= 0) return 0.0;
        return Math.round((runs / (legalBalls / 6.0)) * 100.0) / 100.0;
    }

    private static String key(int innings, Long playerId) {
        return innings + ":" + playerId;
    }

    private static int toInt(Object o) {
        return o == null ? 0 : ((Number) o).intValue();
    }

    private static Long toLong(Object o) {
        return o == null ? null : ((Number) o).longValue();
    }

    private static final class BatterAccumulator {
        int primaryInnings;
        final String teamShort;
        final Long playerId;
        final String name;
        int runs, balls, fours, sixes, inningsCount;
        boolean out;
        String dismissalText;

        BatterAccumulator(int primaryInnings, String teamShort, Long playerId, String name) {
            this.primaryInnings = primaryInnings;
            this.teamShort = teamShort;
            this.playerId = playerId;
            this.name = name;
        }
    }

    private static final class BowlerAccumulator {
        int primaryInnings;
        final String teamShort;
        final Long playerId;
        final String name;
        int legalBalls, runsConceded, wicketsTaken, inningsCount;

        BowlerAccumulator(int primaryInnings, String teamShort, Long playerId, String name) {
            this.primaryInnings = primaryInnings;
            this.teamShort = teamShort;
            this.playerId = playerId;
            this.name = name;
        }
    }

    public record BatterAgg(
        int innings,
        String teamShort,
        Long playerId,
        String name,
        int runs,
        int balls,
        int fours,
        int sixes,
        boolean out,
        String dismissalText
    ) {
        public double strikeRate() { return computeStrikeRate(runs, balls); }
    }

    public record BowlerAgg(
        int innings,
        String teamShort,
        Long playerId,
        String name,
        int legalBalls,
        int runsConceded,
        int wicketsTaken
    ) {
        public String oversBowled() { return formatOvers(legalBalls); }
        public double economy() { return computeEconomy(runsConceded, legalBalls); }
    }

    public record InningsSummary(
        int innings,
        String battingTeam,
        String bowlingTeam,
        int totalRuns,
        int legalBalls,
        int wicketsFallen,
        int runOuts,
        int bowlerWickets,
        int extras,
        int wideRuns,
        int noBallRuns,
        int noBallCount,
        int fours,
        int sixes
    ) {
        public String overs() { return formatOvers(legalBalls); }
        public double runRate() { return computeRunRate(totalRuns, legalBalls); }
    }

    public record FullMatchSummary(
        int totalRuns,
        int legalBalls,
        int wicketsFallen,
        int runOuts,
        int bowlerWickets,
        int extras,
        int wideRuns,
        int noBallRuns,
        int noBallCount,
        int fours,
        int sixes,
        int inningsPlayed
    ) {
        public String overs() { return formatOvers(legalBalls); }
        public double runRate() { return computeRunRate(totalRuns, legalBalls); }
    }

    public record WicketRecord(
        int innings,
        String battingTeam,
        String bowlingTeam,
        int seq,
        String overLabel,
        String dismissedPlayer,
        Long dismissedPlayerId,
        String bowlerName,
        String wicketType
    ) {}

    public record MatchStatsSnapshot(
        String matchId,
        int cycle,
        int currentInnings,
        List<MatchPlayer> roster,
        Map<Integer, InningsSummary> inningsSummaries,
        InningsSummary currentInningsSummary,
        FullMatchSummary fullMatchSummary,
        List<BatterAgg> allBattingByInnings,
        List<BowlerAgg> allBowlingByInnings,
        List<BatterAgg> currentInningsBattingRanked,
        List<BowlerAgg> currentInningsBowlingRanked,
        List<BatterAgg> fullMatchBattingRanked,
        List<BowlerAgg> fullMatchBowlingRanked,
        Map<Long, BatterAgg> currentBatterById,
        Map<Long, BowlerAgg> currentBowlerById,
        List<WicketRecord> allWickets
    ) {
        public List<BatterAgg> battingForInnings(int innings) {
            return allBattingByInnings.stream()
                .filter(b -> b.innings() == innings)
                .sorted(BATTER_RANK_ORDER)
                .toList();
        }

        public List<BowlerAgg> bowlingForInnings(int innings) {
            return allBowlingByInnings.stream()
                .filter(b -> b.innings() == innings)
                .sorted(BOWLER_RANK_ORDER)
                .toList();
        }

        public List<WicketRecord> wicketsForInnings(int innings) {
            return allWickets.stream()
                .filter(w -> w.innings() == innings)
                .toList();
        }
    }
}
