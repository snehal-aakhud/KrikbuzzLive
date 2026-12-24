package com.krikbuzzlive.service;

import com.krikbuzzlive.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Drives the always-live demonstration match at a steady rate without cumulative
 * fixedDelay drift from database transaction latency. An AtomicBoolean guard
 * prevents overlapping simulation ticks if a run ever takes longer than one interval.
 */
@Component
public class MatchSimulationScheduler {

    private static final Logger log = LoggerFactory.getLogger(MatchSimulationScheduler.class);

    private final MatchSimulationService simulationService;
    private final AppProperties appProperties;
    private final AtomicBoolean tickInProgress = new AtomicBoolean(false);

    public MatchSimulationScheduler(MatchSimulationService simulationService, AppProperties appProperties) {
        this.simulationService = simulationService;
        this.appProperties = appProperties;
    }

    @Scheduled(fixedRateString = "${app.simulator.interval-ms:3000}", initialDelayString = "${app.simulator.initial-delay-ms:8000}")
    public void tickDemoMatch() {
        if (!appProperties.getSimulator().isEnabled()) {
            return;
        }
        String matchId = appProperties.getSimulator().getDefaultMatchId();
        if (!tickInProgress.compareAndSet(false, true)) {
            log.debug("Skipping overlapping simulator tick for match {} (previous tick still running)", matchId);
            return;
        }
        try {
            simulationService.recordNextBall(matchId);
        } catch (Exception ex) {
            log.warn("Simulator tick failed for match {}: {}", matchId, ex.getMessage());
        } finally {
            tickInProgress.set(false);
        }
    }

    public boolean isTickInProgress() {
        return tickInProgress.get();
    }
}
