package com.krikbuzzlive.service;

import com.krikbuzzlive.dto.ChatMessageDto;
import com.krikbuzzlive.dto.ChatRequest;
import com.krikbuzzlive.entity.ChatMessage;
import com.krikbuzzlive.exception.ApiException;
import com.krikbuzzlive.exception.ModerationException;
import com.krikbuzzlive.repository.ChatMessageRepository;
import com.krikbuzzlive.repository.MatchRepository;
import com.krikbuzzlive.security.UserPrincipal;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Service
public class ChatService {

    private final ChatMessageRepository chatMessageRepository;
    private final MatchRepository matchRepository;
    private final ChatRateLimiter chatRateLimiter;
    private final GroqAiService groqAiService;
    private final MatchWebSocketBroadcaster broadcaster;

    public ChatService(
        ChatMessageRepository chatMessageRepository,
        MatchRepository matchRepository,
        ChatRateLimiter chatRateLimiter,
        GroqAiService groqAiService,
        MatchWebSocketBroadcaster broadcaster
    ) {
        this.chatMessageRepository = chatMessageRepository;
        this.matchRepository = matchRepository;
        this.chatRateLimiter = chatRateLimiter;
        this.groqAiService = groqAiService;
        this.broadcaster = broadcaster;
    }

    @Transactional(readOnly = true)
    public List<ChatMessageDto> getRecentMessages(String matchId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        List<ChatMessage> desc = chatMessageRepository.findByMatchIdOrderByCreatedAtDesc(matchId, PageRequest.of(0, safeLimit));
        List<ChatMessage> asc = new ArrayList<>(desc);
        Collections.reverse(asc);
        return asc.stream().map(ChatMessageDto::from).toList();
    }

    @Transactional
    public ChatMessageDto postMessage(String matchId, UserPrincipal user, ChatRequest request) {
        if (!matchRepository.existsById(matchId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "Match not found: " + matchId);
        }

        String text = request.message().trim();
        if (text.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_MESSAGE", "Message cannot be empty.");
        }

        // 1. Enforce max 5 messages per user per 10 seconds
        chatRateLimiter.checkAndRecord(user.getId());

        // 2. AI moderation BEFORE saving
        LocalModerationService.ModerationVerdict verdict = groqAiService.moderateChatMessage(text);
        if (!verdict.allowed()) {
            if ("MODERATION_UNAVAILABLE".equals(verdict.source())) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MODERATION_UNAVAILABLE", verdict.reason());
            }
            throw new ModerationException(
                "Message blocked by content moderation.",
                verdict.reason() != null ? verdict.reason() : "Abusive content is not allowed."
            );
        }

        // 3. Persist first, then broadcast strictly after DB commit
        ChatMessage saved = chatMessageRepository.saveAndFlush(new ChatMessage(
            matchId,
            user.getId(),
            user.getName(),
            user.getRole().name(),
            text,
            verdict.source()
        ));

        ChatMessageDto dto = ChatMessageDto.from(saved);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    broadcaster.broadcastChat(dto);
                }
            });
        } else {
            broadcaster.broadcastChat(dto);
        }
        return dto;
    }
}
