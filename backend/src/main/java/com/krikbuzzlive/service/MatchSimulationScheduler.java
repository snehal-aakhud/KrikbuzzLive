package com.krikbuzzlive.service;

import com.krikbuzzlive.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class MatchSimulationScheduler {

    private static final Logger log = LoggerFactory.getLogger(MatchSimulationScheduler.class);

    private final MatchSimulationService simulationService;
    private final AppProperties appProperties;

    public MatchSimulationScheduler(MatchSimulationService simulationService, AppProperties appProperties) {
        this.simulationService = simulationService;
        this.appProperties = appProperties;
    }

    @Scheduled(fixedDelayString = "${app.simulator.interval-ms:3000}", initialDelay = 2000)
    public void tickDemoMatch() {
        if (!appProperties.getSimulator().isEnabled()) {
            return;
        }
        String matchId = appProperties.getSimulator().getDefaultMatchId();
        try {
            simulationService.recordNextBall(matchId);
        } catch (Exception ex) {
            log.warn("Simulator tick failed for match {}: {}", matchId, ex.getMessage());
        }
    }
}
