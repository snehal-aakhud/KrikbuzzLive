package com.krikbuzzlive.controller;

import com.krikbuzzlive.config.AppProperties;
import com.krikbuzzlive.dto.HealthResponseDto;
import com.krikbuzzlive.repository.MatchRepository;
import com.krikbuzzlive.service.GroqAiService;
import com.krikbuzzlive.service.MatchWebSocketBroadcaster;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final MatchRepository matchRepository;
    private final AppProperties appProperties;
    private final GroqAiService groqAiService;
    private final MatchWebSocketBroadcaster broadcaster;

    public HealthController(
        MatchRepository matchRepository,
        AppProperties appProperties,
        GroqAiService groqAiService,
        MatchWebSocketBroadcaster broadcaster
    ) {
        this.matchRepository = matchRepository;
        this.appProperties = appProperties;
        this.groqAiService = groqAiService;
        this.broadcaster = broadcaster;
    }

    @GetMapping
    public ResponseEntity<HealthResponseDto> health() {
        long matchCount = 0;
        String dbStatus = "UP";
        try {
            matchCount = matchRepository.count();
        } catch (Exception ex) {
            dbStatus = "DOWN";
        }
        String overall = "UP".equals(dbStatus) ? "UP" : "DEGRADED";
        return ResponseEntity.ok(new HealthResponseDto(
            overall,
            dbStatus,
            appProperties.getSimulator().isEnabled(),
            matchCount,
            groqAiService.isConfigured(),
            broadcaster.getConnectedClientCount(),
            Instant.now()
        ));
    }
}
