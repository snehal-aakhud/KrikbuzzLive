package com.krikbuzzlive.controller;

import com.krikbuzzlive.dto.*;
import com.krikbuzzlive.service.MatchService;
import com.krikbuzzlive.service.MatchSimulationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/matches")
public class MatchController {

    private final MatchService matchService;
    private final MatchSimulationService simulationService;

    public MatchController(MatchService matchService, MatchSimulationService simulationService) {
        this.matchService = matchService;
        this.simulationService = simulationService;
    }

    @GetMapping
    public ResponseEntity<List<MatchSummaryDto>> listMatches() {
        return ResponseEntity.ok(matchService.listMatches());
    }

    @GetMapping("/{id}")
    public ResponseEntity<MatchDetailDto> getMatch(@PathVariable String id) {
        return ResponseEntity.ok(matchService.getMatchDetail(id));
    }

    @GetMapping("/{id}/balls")
    public ResponseEntity<BallsResponseDto> getBalls(
        @PathVariable String id,
        @RequestParam(defaultValue = "0") int since
    ) {
        return ResponseEntity.ok(matchService.getBallsSince(id, since));
    }

    @PostMapping("/{id}/simulate")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<SimulateResponseDto> simulate(
        @PathVariable String id,
        @Valid @RequestBody(required = false) SimulateRequest request
    ) {
        int count = request == null ? 1 : request.resolvedCount();
        List<DeliveryDto> generated = new ArrayList<>();
        MatchSummaryDto latestMatch = null;
        for (int i = 0; i < count; i++) {
            MatchSimulationService.SimulatedBallResult result = simulationService.recordNextBall(id);
            generated.add(result.ball());
            latestMatch = result.match();
        }
        return ResponseEntity.ok(new SimulateResponseDto(id, generated.size(), generated, latestMatch));
    }
}
