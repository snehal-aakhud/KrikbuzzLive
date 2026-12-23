package com.krikbuzzlive.controller;

import com.krikbuzzlive.dto.ChatMessageDto;
import com.krikbuzzlive.dto.ChatRequest;
import com.krikbuzzlive.security.UserPrincipal;
import com.krikbuzzlive.service.ChatService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/matches/{id}/chat")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @GetMapping
    public ResponseEntity<List<ChatMessageDto>> getMessages(
        @PathVariable String id,
        @RequestParam(defaultValue = "50") int limit
    ) {
        return ResponseEntity.ok(chatService.getRecentMessages(id, limit));
    }

    @PostMapping
    public ResponseEntity<ChatMessageDto> postMessage(
        @PathVariable String id,
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody ChatRequest request
    ) {
        ChatMessageDto saved = chatService.postMessage(id, principal, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }
}
