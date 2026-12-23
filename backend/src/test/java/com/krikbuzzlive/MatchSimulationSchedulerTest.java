package com.krikbuzzlive;

import com.krikbuzzlive.config.AppProperties;
import com.krikbuzzlive.entity.Match;
import com.krikbuzzlive.entity.MatchPlayer;
import com.krikbuzzlive.repository.DeliveryRepository;
import com.krikbuzzlive.repository.MatchPlayerRepository;
import com.krikbuzzlive.repository.MatchRepository;
import com.krikbuzzlive.service.MatchSimulationScheduler;
import com.krikbuzzlive.service.MatchSimulationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.context.ActiveProfiles;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class MatchSimulationSchedulerTest {

    @Autowired
    private MatchSimulationService simulationService;

    @Autowired
    private MatchRepository matchRepository;

    @Autowired
    private MatchPlayerRepository playerRepository;

    @Autowired
    private DeliveryRepository deliveryRepository;

    private AppProperties enabledProps() {
        AppProperties props = new AppProperties();
        props.getSimulator().setEnabled(true);
        props.getSimulator().setDefaultMatchId("demo");
        props.getSimulator().setIntervalMs(3000L);
        return props;
    }

    @Test
    void schedulerUsesFixedRateInsteadOfFixedDelay() throws NoSuchMethodException {
        Method method = MatchSimulationScheduler.class.getMethod("tickDemoMatch");
        Scheduled scheduled = method.getAnnotation(Scheduled.class);
        assertNotNull(scheduled, "tickDemoMatch must be annotated with @Scheduled");
        assertEquals("${app.simulator.interval-ms:3000}", scheduled.fixedRateString());
        assertEquals("", scheduled.fixedDelayString(), "Must not use fixedDelayString which drifts with DB latency");
        assertEquals(-1L, scheduled.fixedDelay(), "Must not use fixedDelay");
    }

    @Test
    void disabledSimulatorDoesNotInvokeService() {
        MatchSimulationService mockSim = mock(MatchSimulationService.class);
        AppProperties props = new AppProperties();
        props.getSimulator().setEnabled(false);

        MatchSimulationScheduler scheduler = new MatchSimulationScheduler(mockSim, props);
        scheduler.tickDemoMatch();

        verifyNoInteractions(mockSim);
        assertFalse(scheduler.isTickInProgress());
    }

    @Test
    void preventsOverlappingConcurrentTicksAndResumesAfterCompletion() throws Exception {
        MatchSimulationService mockSim = mock(MatchSimulationService.class);
        MatchSimulationScheduler scheduler = new MatchSimulationScheduler(mockSim, enabledProps());

        CountDownLatch enteredFirst = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        AtomicInteger callCount = new AtomicInteger(0);

        when(mockSim.recordNextBall("demo")).thenAnswer(inv -> {
            int n = callCount.incrementAndGet();
            if (n == 1) {
                enteredFirst.countDown();
                releaseFirst.await(5, TimeUnit.SECONDS);
            }
            return null;
        });

        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            Future<?> first = pool.submit(scheduler::tickDemoMatch);
            assertTrue(enteredFirst.await(3, TimeUnit.SECONDS));
            assertTrue(scheduler.isTickInProgress());

            // Fire 3 overlapping ticks while tick #1 is still inside recordNextBall()
            List<Future<?>> overlaps = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                overlaps.add(pool.submit(scheduler::tickDemoMatch));
            }
            for (Future<?> f : overlaps) {
                f.get(3, TimeUnit.SECONDS);
            }
            assertEquals(1, callCount.get(), "Overlapping ticks must be skipped while first tick is running");

            // Release tick #1 and verify guard resets so next tick executes cleanly
            releaseFirst.countDown();
            first.get(3, TimeUnit.SECONDS);
            assertFalse(scheduler.isTickInProgress());

            scheduler.tickDemoMatch();
            assertEquals(2, callCount.get(), "Next tick after completion must execute normally");
            assertFalse(scheduler.isTickInProgress());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void exceptionReleasesOverlapGuardForSubsequentTicks() {
        MatchSimulationService mockSim = mock(MatchSimulationService.class);
        MatchSimulationScheduler scheduler = new MatchSimulationScheduler(mockSim, enabledProps());

        when(mockSim.recordNextBall("demo"))
            .thenThrow(new RuntimeException("Simulated transient DB error"))
            .thenReturn(null);

        assertDoesNotThrow(scheduler::tickDemoMatch);
        assertFalse(scheduler.isTickInProgress(), "Guard must reset even when simulation throws");

        assertDoesNotThrow(scheduler::tickDemoMatch);
        verify(mockSim, times(2)).recordNextBall("demo");
    }

    @Test
    void fixedRateScheduleAvoidsCumulativeDriftUnderDbLatency() throws Exception {
        MatchSimulationService mockSim = mock(MatchSimulationService.class);
        MatchSimulationScheduler scheduler = new MatchSimulationScheduler(mockSim, enabledProps());

        int expectedTicks = 5;
        long intervalMs = 150L;
        long dbWorkMs = 80L;

        CountDownLatch latch = new CountDownLatch(expectedTicks);
        List<Long> startTimesMs = Collections.synchronizedList(new ArrayList<>());

        when(mockSim.recordNextBall("demo")).thenAnswer(inv -> {
            startTimesMs.add(System.currentTimeMillis());
            Thread.sleep(dbWorkMs);
            latch.countDown();
            return null;
        });

        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
        try {
            long t0 = System.currentTimeMillis();
            executor.scheduleAtFixedRate(scheduler::tickDemoMatch, 0, intervalMs, TimeUnit.MILLISECONDS);
            assertTrue(latch.await(3, TimeUnit.SECONDS), "Expected all fixed-rate ticks to complete");

            long spanMs = startTimesMs.get(expectedTicks - 1) - startTimesMs.get(0);
            long idealFixedRateSpan = (expectedTicks - 1) * intervalMs;            // 600ms
            long fixedDelaySpan = (expectedTicks - 1) * (intervalMs + dbWorkMs);   // 920ms

            assertTrue(spanMs < fixedDelaySpan - 100L,
                "Expected fixed-rate span (~" + idealFixedRateSpan + "ms) without fixedDelay drift (" + fixedDelaySpan + "ms), got " + spanMs + "ms (total " + (System.currentTimeMillis() - t0) + "ms)");
            assertEquals(expectedTicks, startTimesMs.size());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentRecordNextBallPreservesContiguousSeqAndCycleRollover() throws Exception {
        String matchId = "sim-concurrency-test";
        deliveryRepository.deleteAll(deliveryRepository.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(matchId, 0));
        playerRepository.deleteAll(playerRepository.findByMatchIdOrderByTeamShortAscBattingOrderAsc(matchId));
        matchRepository.findById(matchId).ifPresent(matchRepository::delete);

        Match match = new Match();
        match.setId(matchId);
        match.setTitle("Concurrency A vs B");
        match.setVenue("Test Ground");
        match.setFormat("T20");
        match.setOversLimit(1); // 1 over per innings so cycle rollover happens quickly!
        match.setTeamAName("Team Alpha");
        match.setTeamAShort("ALP");
        match.setTeamAColor("#00E676");
        match.setTeamBName("Team Beta");
        match.setTeamBShort("BET");
        match.setTeamBColor("#38BDF8");
        match.setStatus("LIVE");
        match.setCycle(1);
        match.setInnings(1);
        match.setBattingTeam("ALP");
        match.setBowlingTeam("BET");
        match.setUpdatedAt(Instant.now());
        matchRepository.saveAndFlush(match);

        List<MatchPlayer> squad = new ArrayList<>();
        for (int i = 1; i <= 11; i++) {
            squad.add(new MatchPlayer(matchId, "ALP", "Alpha " + i, i <= 5 ? "BAT" : "BOWL", i));
            squad.add(new MatchPlayer(matchId, "BET", "Beta " + i, i <= 5 ? "BAT" : "BOWL", i));
        }
        List<MatchPlayer> saved = playerRepository.saveAllAndFlush(squad);
        List<MatchPlayer> alp = saved.stream().filter(p -> "ALP".equals(p.getTeamShort())).toList();
        List<MatchPlayer> bet = saved.stream().filter(p -> "BET".equals(p.getTeamShort())).toList();
        match.setStrikerId(alp.get(0).getId());
        match.setNonStrikerId(alp.get(1).getId());
        match.setBowlerId(bet.get(10).getId());
        matchRepository.saveAndFlush(match);

        // Fire 20 concurrent deliveries (enough to cross innings 1 -> innings 2 -> cycle 2!)
        int totalCalls = 20;
        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<Future<Integer>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < totalCalls; i++) {
                futures.add(pool.submit(() -> simulationService.recordNextBall(matchId).ball().seq()));
            }
            Set<Integer> seqs = new HashSet<>();
            for (Future<Integer> f : futures) {
                seqs.add(f.get(15, TimeUnit.SECONDS));
            }

            assertEquals(totalCalls, seqs.size(), "Every concurrent delivery must receive a unique seq");
            for (int s = 1; s <= totalCalls; s++) {
                assertTrue(seqs.contains(s), "Missing seq #" + s + " (must be contiguous 1.." + totalCalls + ")");
            }

            Match updated = matchRepository.findById(matchId).orElseThrow();
            assertEquals(totalCalls, updated.getLastSeq());
            assertTrue(updated.getCycle() >= 2 || updated.getInnings() == 2,
                "Expected 1-over match to progress past innings 1 (cycle=" + updated.getCycle() + ", innings=" + updated.getInnings() + ")");
            assertEquals(totalCalls, deliveryRepository.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(matchId, 0).size());
        } finally {
            pool.shutdownNow();
        }
    }
}
