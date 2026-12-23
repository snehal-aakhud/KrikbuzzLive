package com.krikbuzzlive.controller;

import com.krikbuzzlive.dto.AskRequest;
import com.krikbuzzlive.dto.AskResponseDto;
import com.krikbuzzlive.service.MatchQueryAiService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/matches/{id}/ask")
public class AskController {

    private final MatchQueryAiService matchQueryAiService;

    public AskController(MatchQueryAiService matchQueryAiService) {
        this.matchQueryAiService = matchQueryAiService;
    }

    @PostMapping
    public ResponseEntity<AskResponseDto> ask(
        @PathVariable String id,
        @Valid @RequestBody AskRequest request
    ) {
        return ResponseEntity.ok(matchQueryAiService.askMatch(id, request.question()));
    }
}
