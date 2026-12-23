package com.krikbuzzlive.controller;

import com.krikbuzzlive.dto.LeaderboardEntryDto;
import com.krikbuzzlive.dto.PredictionDto;
import com.krikbuzzlive.dto.PredictionRequest;
import com.krikbuzzlive.security.UserPrincipal;
import com.krikbuzzlive.service.PredictionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/matches/{id}")
public class PredictionController {

    private final PredictionService predictionService;

    public PredictionController(PredictionService predictionService) {
        this.predictionService = predictionService;
    }

    @PostMapping("/predictions")
    public ResponseEntity<PredictionDto> createPrediction(
        @PathVariable String id,
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody PredictionRequest request
    ) {
        PredictionDto created = predictionService.placePrediction(id, principal.getId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/predictions/me")
    public ResponseEntity<List<PredictionDto>> getMyPredictions(
        @PathVariable String id,
        @AuthenticationPrincipal UserPrincipal principal
    ) {
        return ResponseEntity.ok(predictionService.getUserPredictions(id, principal.getId()));
    }

    @GetMapping("/leaderboard")
    public ResponseEntity<List<LeaderboardEntryDto>> getLeaderboard(@PathVariable String id) {
        return ResponseEntity.ok(predictionService.getLeaderboard(id));
    }
}
